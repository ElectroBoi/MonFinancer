package com.monfinancer.core

import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs

/** A line of recognised text and where it sits on the photo, in pixels. */
data class TextLine(val text: String, val left: Int, val top: Int, val bottom: Int)

data class Field<T>(val value: T, val confidence: Double)

data class ReceiptFields(
    val total: Field<Long>? = null,
    val merchant: Field<String>? = null,
    val date: Field<LocalDate>? = null,
    val time: LocalTime? = null,
    val cardLast4: String? = null,
    /** True when the printed numbers add up to [total]. */
    val totalChecksOut: Boolean = false
)

/** Rule-based receipt reader: rows from positions, label anchors, then an arithmetic cross-check. */
object ReceiptParser {
    private val TOTAL_LABELS = listOf(
        "grand total" to 0.95, "total bayar" to 0.95, "total belanja" to 0.93, "total tagihan" to 0.95,
        "total pembayaran" to 0.95, "jumlah bayar" to 0.93, "amount due" to 0.93, "total amount" to 0.93,
        "net total" to 0.9, "total" to 0.88, "jumlah" to 0.75, "tagihan" to 0.75
    )
    private val SUBTOTAL = Regex("""\bsub\s*-?\s*total\b""")
    private val NOT_TOTAL = Regex("""\b(total\s+(item|items|qty|disc|diskon|discount|hemat|pajak|tax|poin)|qty|hemat|kembali(an)?|change)\b""")
    private val TAX = Regex("""\b(pb1|pb 1|ppn|pajak|tax|vat|service|servis|biaya layanan|pembulatan|rounding)\b""")
    private val DISCOUNT = Regex("""\b(diskon|discount|disc|potongan|voucher|hemat)\b""")
    private val CASH = Regex("""\b(tunai|cash|bayar tunai|uang)\b""")
    private val CHANGE = Regex("""\b(kembali(an)?|change)\b""")
    private val PAYMENT = Regex("""\b(debit|debet|kredit|credit|visa|mastercard|gpn|qris|edc|card|kartu)\b""")
    private val NOT_MERCHANT = Regex(
        """\b(struk|nota|receipt|invoice|faktur|npwp|telp?|phone|hp|wa|fax|jl|jln|jalan|kec|kel|kota|kab|rt|rw|""" +
            """kasir|cashier|tanggal|tgl|date|time|jam|meja|table|order|pesanan|selamat datang|welcome|terima kasih|thank you|copy|customer)\b|www|http|@"""
    )
    private val NUMBER = Regex("""(?<![\w.,])(?:rp\.?\s*)?(\d[\dOo]*(?:[.,][\dOo]{3})+(?:[.,]\d{2})?|\d{3,9}(?:[.,]\d{2})?)(?![\w])""", RegexOption.IGNORE_CASE)
    private val NUMERIC_DATE = Regex("""(?<!\d)(\d{1,4})\s?[/.\-]\s?(\d{1,2})\s?[/.\-]\s?(\d{4}|\d{2})(?!\d)""")
    private val WRITTEN_DATE = Regex("""(?<!\d)(\d{1,2})[\s\-/]*([A-Za-z]{3,9})[\s\-/,]*(\d{4}|\d{2})(?!\d)""")
    private val CLOCK = Regex("""(?<![\d.,])([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?!\d)""")
    private val CARD = Regex("""(?:[*xX•#]{2,}[\s-]*)(\d{4})(?!\d)""")
    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "mei" to 5, "may" to 5, "jun" to 6, "jul" to 7,
        "agu" to 8, "agt" to 8, "ags" to 8, "aug" to 8, "sep" to 9, "okt" to 10, "oct" to 10, "nov" to 11,
        "des" to 12, "dec" to 12
    )

    fun parse(lines: List<TextLine>, today: LocalDate): ReceiptFields {
        val rows = rows(lines)
        val low = rows.map { it.lowercase() }
        val (total, checks) = total(rows, low)
        val date = rows.firstNotNullOfOrNull { dateIn(it, today) }
        return ReceiptFields(
            total = total,
            merchant = merchant(rows, low),
            date = date,
            time = rows.firstNotNullOfOrNull { row ->
                CLOCK.find(row)?.let { LocalTime.of(it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
            },
            cardLast4 = rows.firstNotNullOfOrNull { CARD.find(it)?.groupValues?.get(1) },
            totalChecksOut = checks
        )
    }

    /** OCR returns the label and the right-aligned price as separate pieces; join those at the same height. */
    fun rows(lines: List<TextLine>): List<String> {
        val rows = mutableListOf<MutableList<TextLine>>()
        for (line in lines.filter { it.text.isNotBlank() }.sortedBy { it.top + it.bottom }) {
            val middle = (line.top + line.bottom) / 2.0
            val row = rows.lastOrNull()
            val fits = row != null && run {
                val rowMiddle = row.map { (it.top + it.bottom) / 2.0 }.average()
                val height = minOf(line.bottom - line.top, row.minOf { it.bottom - it.top }).coerceAtLeast(1)
                abs(middle - rowMiddle) < height * 0.5
            }
            if (fits) row!!.add(line) else rows.add(mutableListOf(line))
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString("  ") { it.text.trim() } }
    }

    private fun numbers(row: String): List<Long> {
        val clean = row.replace(NUMERIC_DATE, " ").replace(CLOCK, " ").replace(CARD, " ")
        return NUMBER.findAll(clean).mapNotNull {
            Rupiah.parse(it.groupValues[1].replace('O', '0').replace('o', '0'))
        }.filter { it in 100..999_999_999 }.toList()
    }

    private fun total(rows: List<String>, low: List<String>): Pair<Field<Long>?, Boolean> {
        var found: Triple<Long, Double, Int>? = null
        search@ for ((label, confidence) in TOTAL_LABELS) {
            val word = Regex("""\b${label.replace(" ", """\s+""")}\b""")
            for (i in rows.indices.reversed()) {
                if (!word.containsMatchIn(low[i]) || SUBTOTAL.containsMatchIn(low[i]) || NOT_TOTAL.containsMatchIn(low[i])) continue
                val here = numbers(rows[i]).lastOrNull()
                if (here != null) { found = Triple(here, confidence, i); break@search }
                val below = rows.getOrNull(i + 1)?.takeIf { r -> r.none(Char::isLetter) || r.trim().lowercase().startsWith("rp") }
                val next = below?.let { numbers(it).lastOrNull() }
                if (next != null) { found = Triple(next, confidence - 0.08, i); break@search }
            }
        }
        val cash = amountAt(rows, low, CASH)
        val change = amountAt(rows, low, CHANGE)
        val paid = if (cash != null && change != null && cash > change) cash - change else null

        if (found == null) {
            if (paid != null) return Field(paid, 0.8) to true
            val biggest = rows.indices
                .filter { !CASH.containsMatchIn(low[it]) && !CHANGE.containsMatchIn(low[it]) && !NOT_MERCHANT.containsMatchIn(low[it]) }
                .flatMap { numbers(rows[it]) }.maxOrNull()
            return biggest?.let { Field(it, 0.4) } to false
        }
        val (value, confidence, at) = found
        val checks = paid == value || addsUp(rows, low, value, at)
        return Field(value, if (checks) 0.99 else confidence) to checks
    }

    private fun amountAt(rows: List<String>, low: List<String>, label: Regex): Long? =
        rows.indices.reversed().firstNotNullOfOrNull { i -> if (label.containsMatchIn(low[i])) numbers(rows[i]).lastOrNull() else null }

    private fun addsUp(rows: List<String>, low: List<String>, total: Long, totalRow: Int): Boolean {
        var items = 0L
        var itemCount = 0
        var extras = 0L
        var subtotal: Long? = null
        for (i in 0 until totalRow) {
            if (NOT_MERCHANT.containsMatchIn(low[i]) || PAYMENT.containsMatchIn(low[i])) continue
            val n = numbers(rows[i]).lastOrNull() ?: continue
            when {
                SUBTOTAL.containsMatchIn(low[i]) -> subtotal = n
                DISCOUNT.containsMatchIn(low[i]) -> extras -= n
                TAX.containsMatchIn(low[i]) -> extras += n
                else -> { items += n; itemCount++ }
            }
        }
        return (subtotal != null && subtotal + extras == total) || (itemCount > 0 && items + extras == total)
    }

    private fun dateIn(row: String, today: LocalDate): Field<LocalDate>? {
        NUMERIC_DATE.findAll(row).forEach { m ->
            val (a, b, c) = m.destructured
            val candidates = if (a.length == 4) {
                listOf(valid(a.toInt(), b.toInt(), c.toInt()) to 0.98)
            } else {
                val year = year(c)
                listOf(valid(year, b.toInt(), a.toInt()) to 0.97, valid(year, a.toInt(), b.toInt()) to 0.75)
            }
            candidates.firstOrNull { (d, _) -> d != null && plausible(d, today) }?.let { return Field(it.first!!, it.second) }
        }
        WRITTEN_DATE.findAll(row).forEach { m ->
            val month = MONTHS[m.groupValues[2].take(3).lowercase()] ?: return@forEach
            val d = valid(year(m.groupValues[3]), month, m.groupValues[1].toInt())
            if (d != null && plausible(d, today)) return Field(d, 0.98)
        }
        return null
    }

    private fun year(s: String) = s.toInt().let { if (it < 100) 2000 + it else it }
    private fun valid(y: Int, m: Int, d: Int): LocalDate? = runCatching { LocalDate.of(y, m, d) }.getOrNull()
    private fun plausible(d: LocalDate, today: LocalDate) = d <= today.plusDays(1) && d >= today.minusYears(3)

    private fun merchant(rows: List<String>, low: List<String>): Field<String>? {
        val i = rows.indices.take(7).firstOrNull { i ->
            val letters = rows[i].count(Char::isLetter)
            letters >= 3 && rows[i].count(Char::isDigit) * 2 <= letters && !NOT_MERCHANT.containsMatchIn(low[i]) &&
                numbers(rows[i]).isEmpty() && NUMERIC_DATE.find(rows[i]) == null
        } ?: return null
        val raw = rows[i].trim { !it.isLetterOrDigit() }.replace(Regex("""\s+"""), " ")
        val name = if (raw.any(Char::isLowerCase)) raw else raw.lowercase().split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        return Field(name, if (i <= 1) 0.9 else 0.7)
    }
}

/** The four corners of a text line, clockwise from top left. */
data class TextQuad(
    val text: String,
    val x0: Float, val y0: Float, val x1: Float, val y1: Float,
    val x2: Float, val y2: Float, val x3: Float, val y3: Float
)

/** Straightens a tilted photo so that a label and its price end up at the same height. */
fun deskew(quads: List<TextQuad>): List<TextLine> {
    val angle = median(quads.map { kotlin.math.atan2((it.y1 - it.y0).toDouble(), (it.x1 - it.x0).toDouble()) })
    val c = kotlin.math.cos(-angle)
    val s = kotlin.math.sin(-angle)
    fun y(px: Float, py: Float) = px * s + py * c
    return quads.map {
        TextLine(
            it.text, (it.x0 * c - it.y0 * s).toInt(),
            ((y(it.x0, it.y0) + y(it.x1, it.y1)) / 2).toInt(), ((y(it.x3, it.y3) + y(it.x2, it.y2)) / 2).toInt()
        )
    }
}
