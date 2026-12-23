package com.myfinancemate.domain.service

import java.util.Calendar
import java.util.Locale
import kotlin.math.abs

/** One line of text as returned by the OCR engine, with its position on the image (pixels). */
data class OcrLine(
    val text: String,
    val left: Int = 0,
    val top: Int = 0,
    val bottom: Int = 0
)

/** Fields pulled out of a receipt. Any field can be null when it could not be found. */
data class ReceiptData(
    val total: Double? = null,
    val merchant: String? = null,
    val date: Long? = null,
    /** True when the total came from a "TOTAL"-style label rather than the largest-amount fallback. */
    val totalFromLabel: Boolean = false,
    val rawText: String = ""
)

/**
 * Rule-based receipt field extraction. Pure Kotlin, no Android or network dependencies, so it
 * runs entirely on-device and can be unit-tested on the JVM.
 *
 * Steps:
 * 1. Group OCR lines into visual rows (ML Kit often returns a label and its amount as separate lines).
 * 2. Total: the amount on the row of the strongest "total" keyword, else the largest plausible amount.
 * 3. Date: the first date-like pattern (day-first is assumed when ambiguous).
 * 4. Merchant: the first text-like row near the top that is not an address, phone or header word.
 */
object ReceiptParser {

    // Ordered from most to least specific; the first keyword that matches a row wins.
    private val TOTAL_KEYWORDS = listOf(
        "grand total", "total amount", "net amount", "amount due", "total due", "balance due",
        "amount payable", "net payable", "net total", "total payable", "total bayar", "total belanja",
        "jumlah bayar", "to pay", "total", "jumlah", "tagihan"
    )

    // Rows with these words hold amounts that are not the bill total.
    private val NON_TOTAL_WORDS = listOf(
        "subtotal", "sub total", "sub-total", "total qty", "total item", "items", "qty",
        "tax", "gst", "cgst", "sgst", "vat", "ppn", "pb1", "discount", "diskon", "saving",
        "change", "kembali", "kembalian", "cash", "tunai", "tendered", "round"
    )

    private val MERCHANT_SKIP_WORDS = listOf(
        "receipt", "invoice", "tax invoice", "bill", "struk", "nota", "gstin", "gst no", "npwp",
        "tel", "phone", "ph:", "mob", "fax", "www", "http", "@", "jl.", "jln", "jalan", "road",
        "street", "st.", "date", "time", "cashier", "kasir", "table", "order", "welcome", "thank"
    )

    // A run of digits with optional "." or "," separators; parseAmount decides which is which.
    private val AMOUNT_REGEX = Regex("""\d[\d.,]*\d|\d""")

    private val MONTHS = mapOf(
        "jan" to 1, "feb" to 2, "mar" to 3, "apr" to 4, "may" to 5, "mei" to 5, "jun" to 6,
        "jul" to 7, "aug" to 8, "agu" to 8, "agt" to 8, "sep" to 9, "oct" to 10, "okt" to 10,
        "nov" to 11, "dec" to 12, "des" to 12
    )

    private val NUMERIC_DATE = Regex("""\b(\d{1,4})[/\-.](\d{1,2})[/\-.](\d{2,4})\b""")
    private val TEXT_DATE_DAY_FIRST = Regex("""\b(\d{1,2})[\s\-]+([A-Za-z]{3,9})[\s\-,]+(\d{2,4})\b""")
    private val TEXT_DATE_MONTH_FIRST = Regex("""\b([A-Za-z]{3,9})\s+(\d{1,2}),?\s+(\d{4})\b""")
    private val TIME = Regex("""\b([01]?\d|2[0-3])[:.]([0-5]\d)(?::[0-5]\d)?\b""")

    /** Upper bound for a single receipt total; filters out phone numbers and IDs. */
    private const val MAX_AMOUNT = 100_000_000.0

    fun parse(lines: List<OcrLine>): ReceiptData {
        val rows = groupIntoRows(lines)
        if (rows.isEmpty()) return ReceiptData()
        val (total, fromLabel) = findTotal(rows)
        return ReceiptData(
            total = total,
            merchant = findMerchant(rows),
            date = findDate(rows),
            totalFromLabel = fromLabel,
            rawText = rows.joinToString("\n")
        )
    }

    /** Convenience for plain text, one entry per line. */
    fun parseText(text: String): ReceiptData =
        parse(text.lines().filter { it.isNotBlank() }.mapIndexed { i, t -> OcrLine(t, 0, i * 10, i * 10 + 8) })

    // ---- Rows -------------------------------------------------------------------------------

    internal fun groupIntoRows(lines: List<OcrLine>): List<String> {
        val sorted = lines.filter { it.text.isNotBlank() }.sortedBy { (it.top + it.bottom) / 2 }
        val rows = mutableListOf<MutableList<OcrLine>>()
        for (line in sorted) {
            val center = (line.top + line.bottom) / 2
            val height = (line.bottom - line.top).coerceAtLeast(1)
            val row = rows.lastOrNull()
            val rowCenter = row?.let { r -> r.sumOf { (it.top + it.bottom) / 2 } / r.size }
            if (row != null && rowCenter != null && abs(center - rowCenter) <= height / 2) {
                row.add(line)
            } else {
                rows.add(mutableListOf(line))
            }
        }
        return rows.map { r -> r.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }
    }

    // ---- Amounts ----------------------------------------------------------------------------

    /**
     * Parses one number written in any common receipt style:
     * 1,234.56 · 1.234,56 · 54.000 (thousands) · 1,23,456.00 (Indian grouping) · 450,50 · 450
     */
    fun parseAmount(token: String): Double? {
        val s = token.replace(Regex("""\s"""), "").trim('.', ',')
        if (s.isEmpty() || !s.any { it.isDigit() }) return null
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        val normalized = when {
            lastDot >= 0 && lastComma >= 0 -> {
                val decimalSep = if (lastDot > lastComma) '.' else ','
                val thousandSep = if (decimalSep == '.') ',' else '.'
                s.replace(thousandSep.toString(), "").replace(decimalSep, '.')
            }
            lastDot >= 0 || lastComma >= 0 -> {
                val sep = if (lastDot >= 0) '.' else ','
                val count = s.count { it == sep }
                val tail = s.substringAfterLast(sep)
                if (count == 1 && tail.length in 1..2) s.replace(sep, '.') else s.replace(sep.toString(), "")
            }
            else -> s
        }
        return normalized.toDoubleOrNull()
    }

    internal fun amountsIn(row: String): List<Double> {
        // Ignore dates and times so "18/12/2026 19:42" never reads as an amount.
        val cleaned = row
            .replace(NUMERIC_DATE, " ")
            .replace(TIME, " ")
            .replace(Regex("""(?i)(rs\.?|inr|rp\.?|idr|usd|\$|₹|€|£)"""), " ")
        return AMOUNT_REGEX.findAll(cleaned)
            .mapNotNull { parseAmount(it.value) }
            .filter { it > 0 && it < MAX_AMOUNT }
            .toList()
    }

    private fun findTotal(rows: List<String>): Pair<Double?, Boolean> {
        val lower = rows.map { it.lowercase(Locale.ROOT) }
        for (keyword in TOTAL_KEYWORDS) {
            // Search bottom-up: the final total sits below subtotals and taxes.
            for (i in rows.indices.reversed()) {
                val row = lower[i]
                if (!row.contains(keyword)) continue
                if (keyword == "total" && NON_TOTAL_WORDS.any { row.contains(it) }) continue
                val onRow = amountsIn(rows[i])
                if (onRow.isNotEmpty()) return onRow.last() to true
                // Amount printed on the next row under the label.
                val next = rows.getOrNull(i + 1)?.let { amountsIn(it) }.orEmpty()
                if (next.isNotEmpty() && NON_TOTAL_WORDS.none { lower[i + 1].contains(it) }) return next.last() to true
            }
        }
        val fallback = rows.indices
            .filter { i -> NON_TOTAL_WORDS.none { lower[i].contains(it) } }
            .flatMap { amountsIn(rows[it]) }
            .maxOrNull()
        return fallback to false
    }

    // ---- Date -------------------------------------------------------------------------------

    private fun findDate(rows: List<String>): Long? {
        for (row in rows) {
            val time = TIME.find(row)
            val hour = time?.groupValues?.get(1)?.toIntOrNull() ?: 12
            val minute = time?.groupValues?.get(2)?.toIntOrNull() ?: 0

            NUMERIC_DATE.find(row)?.let { m ->
                val (a, b, c) = m.destructured
                val ymd = if (a.length == 4) {
                    Triple(a.toInt(), b.toInt(), c.toInt())
                } else {
                    var day = a.toInt()
                    var month = b.toInt()
                    if (month > 12 && day <= 12) { val t = day; day = month; month = t } // US style
                    Triple(fullYear(c.toInt()), month, day)
                }
                toMillis(ymd.first, ymd.second, ymd.third, hour, minute)?.let { return it }
            }
            TEXT_DATE_DAY_FIRST.find(row)?.let { m ->
                val month = monthOf(m.groupValues[2])
                if (month != null) toMillis(fullYear(m.groupValues[3].toInt()), month, m.groupValues[1].toInt(), hour, minute)?.let { return it }
            }
            TEXT_DATE_MONTH_FIRST.find(row)?.let { m ->
                val month = monthOf(m.groupValues[1])
                if (month != null) toMillis(m.groupValues[3].toInt(), month, m.groupValues[2].toInt(), hour, minute)?.let { return it }
            }
        }
        return null
    }

    private fun monthOf(word: String): Int? = MONTHS[word.take(3).lowercase(Locale.ROOT)]

    private fun fullYear(y: Int) = if (y < 100) 2000 + y else y

    private fun toMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long? {
        if (year !in 2000..2100 || month !in 1..12 || day !in 1..31) return null
        val cal = Calendar.getInstance().apply {
            isLenient = false
            clear()
            set(year, month - 1, day, hour, minute, 0)
        }
        return runCatching { cal.timeInMillis }.getOrNull()
    }

    // ---- Merchant ---------------------------------------------------------------------------

    private fun findMerchant(rows: List<String>): String? {
        return rows.take(6).firstOrNull { row ->
            val lower = row.lowercase(Locale.ROOT)
            val letters = row.count { it.isLetter() }
            val digits = row.count { it.isDigit() }
            letters >= 3 && digits <= letters / 2 &&
                MERCHANT_SKIP_WORDS.none { lower.contains(it) } &&
                NUMERIC_DATE.find(row) == null
        }?.let(::tidyName)
    }

    private fun tidyName(name: String): String {
        val trimmed = name.trim().trim('*', '-', '=', '_', '.').trim()
        if (trimmed.any { it.isLowerCase() }) return trimmed
        return trimmed.lowercase(Locale.ROOT).split(' ').joinToString(" ") { w ->
            w.replaceFirstChar { it.titlecase(Locale.ROOT) }
        }
    }
}
