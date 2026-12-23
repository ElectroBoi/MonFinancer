package com.monfinancer.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong

data class RecurringPayment(
    val name: String,
    val key: String,
    val direction: Direction,
    val category: Category,
    val amount: Long,
    val everyDays: Int,
    val times: Int,
    val nextDue: LocalDate,
    val entryIds: Set<String>,
    internal val dayOfMonth: Int
) {
    val isMonthly: Boolean get() = everyDays == 30

    /** Due dates from [nextDue] up to and including [end]. */
    fun dueUntil(end: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var d = nextDue
        while (d <= end) {
            out += d
            d = if (isMonthly) onDay(YearMonth.from(d).plusMonths(1), dayOfMonth) else d.plusDays(everyDays.toLong())
        }
        return out
    }
}

internal fun onDay(month: YearMonth, day: Int): LocalDate = month.atDay(minOf(day, month.lengthOfMonth()))

/** Finds bills, subscriptions and salaries: same name, similar amount, steady gap between dates. */
object RecurringDetector {
    private class Cycle(val days: Int, val shortest: Int, val longest: Int, val wobble: Double)
    private val CYCLES = listOf(Cycle(7, 7, 7, 0.5), Cycle(14, 13, 15, 1.0), Cycle(30, 27, 33, 3.0))

    fun detect(entries: List<Entry>, today: LocalDate): List<RecurringPayment> = entries
        .filter { it.category != Category.TRANSFER && it.merchant.isNotBlank() && it.date <= today }
        .groupBy { it.direction to MerchantText.normalize(it.merchant) }
        .flatMap { (key, group) -> amountGroups(group).mapNotNull { find(key.second, it, today) } }
        .sortedBy { it.nextDue }

    /** Splits one merchant's payments where the amount jumps by more than 15%. */
    private fun amountGroups(group: List<Entry>): List<List<Entry>> {
        val out = mutableListOf<MutableList<Entry>>()
        for (e in group.sortedBy { it.amount }) {
            val current = out.lastOrNull()
            if (current != null && e.amount <= current.last().amount * 1.15) current += e else out += mutableListOf(e)
        }
        return out
    }

    private fun find(key: String, group: List<Entry>, today: LocalDate): RecurringPayment? {
        val byDate = group.sortedBy { it.at }
        val dates = byDate.map { it.date }.distinct()
        if (dates.size < 3 || dates.size != byDate.size) return null
        val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b).toDouble() }
        val typical = median(gaps)
        val cycle = CYCLES.firstOrNull { typical >= it.shortest && typical <= it.longest } ?: return null
        if (medianAbsoluteDeviation(gaps) > cycle.wobble) return null
        if (gaps.count { abs(it - typical) > cycle.wobble * 2 + 1 } > gaps.size / 4) return null

        val last = dates.last()
        val day = median(dates.map { it.dayOfMonth.toDouble() }).roundToLong().toInt()
            .let { d -> if (abs(d - last.dayOfMonth) > 4) last.dayOfMonth else d }
        val due = if (cycle.days == 30) onDay(YearMonth.from(last).plusMonths(1), day) else last.plusDays(cycle.days.toLong())
        // A bill missed by more than half a cycle has probably been cancelled.
        if (ChronoUnit.DAYS.between(due, today) > cycle.days / 2) return null
        val latest = byDate.last()
        return RecurringPayment(
            name = latest.merchant, key = key, direction = latest.direction, category = latest.category,
            amount = median(byDate.takeLast(3).map { it.amount.toDouble() }).roundToLong(),
            everyDays = cycle.days, times = byDate.size, nextDue = maxOf(due, today),
            entryIds = byDate.mapTo(HashSet()) { it.id }, dayOfMonth = day
        )
    }
}
