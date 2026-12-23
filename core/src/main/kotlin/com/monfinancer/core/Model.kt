package com.monfinancer.core

import java.time.LocalDate
import java.time.LocalDateTime

enum class Direction { IN, OUT }

enum class Source { MANUAL, NOTIFICATION, RECEIPT }

enum class Bucket { NEEDS, WANTS, SAVINGS, NONE }

/** [countsAsSpending] is false for money that moves without being consumed. */
enum class Category(val label: String, val bucket: Bucket, val countsAsSpending: Boolean = true) {
    GROCERIES("Groceries", Bucket.NEEDS),
    DINING("Dining & delivery", Bucket.WANTS),
    TRANSPORT("Transport", Bucket.NEEDS),
    BILLS("Bills & utilities", Bucket.NEEDS),
    HOUSING("Housing", Bucket.NEEDS),
    HEALTH("Health", Bucket.NEEDS),
    EDUCATION("Education", Bucket.NEEDS),
    SHOPPING("Shopping", Bucket.WANTS),
    FUN("Fun", Bucket.WANTS),
    OTHER("Other", Bucket.WANTS),
    SAVINGS("Savings", Bucket.SAVINGS, countsAsSpending = false),
    TRANSFER("Own transfer", Bucket.NONE, countsAsSpending = false),
    INCOME("Income", Bucket.NONE, countsAsSpending = false);

    companion object {
        val spending: List<Category> = entries.filter { it.countsAsSpending }
        fun of(name: String?): Category = entries.firstOrNull { it.name == name } ?: OTHER
    }
}

/** One line of the ledger. Amounts are whole rupiah and always positive. */
data class Entry(
    val id: String,
    val amount: Long,
    val direction: Direction,
    val merchant: String,
    val category: Category,
    val at: LocalDateTime,
    val source: Source = Source.MANUAL
) {
    val date: LocalDate get() = at.toLocalDate()
    val isSpending: Boolean get() = direction == Direction.OUT && category.countsAsSpending
}

object Rupiah {
    private val GROUPED = Regex("""^\d{1,3}(?:[.,]\d{3})+$""")
    private val DECIMAL_TAIL = Regex("""[.,]\d{1,2}$""")

    /** Reads "54.000", "54,000", "Rp 1.234.500,00" and "54000" as whole rupiah. */
    fun parse(raw: String): Long? {
        var s = raw.replace(Regex("""(?i)rp\.?|idr|\s"""), "").trim('.', ',', '-', '+')
        if (s.isEmpty()) return null
        if (!GROUPED.matches(s)) s = s.replace(DECIMAL_TAIL, "")
        if (s.any { !it.isDigit() } && !GROUPED.matches(s)) return null
        return s.filter(Char::isDigit).takeIf { it.length in 1..15 }?.toLong()
    }

    fun format(amount: Long): String {
        val digits = kotlin.math.abs(amount).toString().reversed().chunked(3).joinToString(".").reversed()
        return (if (amount < 0) "−Rp " else "Rp ") + digits
    }

    /** Short form used in tight spaces: 54 rb, 1,24 jt, 2,5 M. */
    fun short(amount: Long): String {
        val a = kotlin.math.abs(amount)
        val sign = if (amount < 0) "−" else ""
        fun scaled(unit: Long, suffix: String): String {
            val hundredths = Math.round(a * 100.0 / unit)
            val whole = hundredths / 100
            val frac = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
            return "$sign$whole${if (frac.isEmpty()) "" else ",$frac"} $suffix"
        }
        return when {
            a >= 999_995_000 -> scaled(1_000_000_000, "M")
            a >= 999_500 -> scaled(1_000_000, "jt")
            a >= 1_000 -> "$sign${Math.round(a / 1000.0)} rb"
            else -> "$sign$a"
        }
    }
}
