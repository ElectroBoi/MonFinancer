package com.monfinancer.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.roundToLong

data class SafeToSpend(
    val balance: Long, val billsDue: Long, val savings: Long, val buffer: Long,
    val payday: LocalDate, val daysLeft: Int
) {
    /** Below zero means money is already short. */
    val left: Long get() = balance - billsDue - savings - buffer
    val amount: Long get() = left.coerceAtLeast(0)
    val perDay: Long get() = amount / daysLeft
}

data class UnusualSpending(val category: Category, val thisWeek: Long, val usualWeek: Long, val z: Double) {
    val times: Double get() = thisWeek.toDouble() / usualWeek
}

data class GoalPlan(val monthsLeft: Int?, val finish: YearMonth?)

object Planner {
    /** Next payday strictly after today; day 31 means the last day of short months. */
    fun nextPayday(today: LocalDate, day: Int): LocalDate {
        val thisMonth = onDay(YearMonth.from(today), day)
        return if (thisMonth > today) thisMonth else onDay(YearMonth.from(today).plusMonths(1), day)
    }

    fun safeToSpend(
        balance: Long, recurring: List<RecurringPayment>, savings: Long, buffer: Long, today: LocalDate, paydayDay: Int
    ): SafeToSpend {
        val payday = nextPayday(today, paydayDay)
        val bills = recurring.filter { it.direction == Direction.OUT }
            .sumOf { r -> r.amount * r.dueUntil(payday.minusDays(1)).size }
        return SafeToSpend(balance, bills, savings, buffer, payday, ChronoUnit.DAYS.between(today, payday).toInt())
    }

    /** Everyday spending per day, from the first record to yesterday, without recurring bills. */
    fun dailySpending(entries: List<Entry>, recurring: List<RecurringPayment>, today: LocalDate, maxDays: Long = 365): List<Double> {
        val fixed = recurring.flatMapTo(HashSet()) { it.entryIds }
        val first = maxOf(entries.minOfOrNull { it.date } ?: return emptyList(), today.minusDays(maxDays))
        val days = ChronoUnit.DAYS.between(first, today).toInt()
        if (days <= 0) return emptyList()
        val out = DoubleArray(days)
        entries.filter { it.isSpending && it.id !in fixed && it.date >= first && it.date < today }
            .forEach { out[ChronoUnit.DAYS.between(first, it.date).toInt()] += it.amount.toDouble() }
        return out.toList()
    }

    /** Robust z-score of the last 7 days against up to 12 earlier weeks. Needs 6 weeks of records. */
    fun unusual(entries: List<Entry>, today: LocalDate): List<UnusualSpending> {
        val spending = entries.filter { it.isSpending && it.date <= today }
        val first = spending.minOfOrNull { it.date } ?: return emptyList()
        val weeks = ((ChronoUnit.DAYS.between(first, today) + 1) / 7 - 1).coerceAtMost(12).toInt()
        if (weeks < 6) return emptyList()
        return spending.groupBy { it.category }.mapNotNull { (category, list) ->
            val totals = DoubleArray(weeks + 1)
            list.forEach { e ->
                val w = (ChronoUnit.DAYS.between(e.date, today) / 7).toInt()
                if (w <= weeks) totals[w] += e.amount.toDouble()
            }
            val past = totals.drop(1)
            val usual = median(past)
            if (usual <= 0) return@mapNotNull null
            val spread = maxOf(1.4826 * medianAbsoluteDeviation(past), usual * 0.1)
            val z = (totals[0] - usual) / spread
            if (z > 3 && totals[0] > usual * 1.3) UnusualSpending(category, totals[0].roundToLong(), usual.roundToLong(), z) else null
        }.sortedByDescending { it.z }
    }

    /** Starting budgets: usual month per category, trimmed to 50% needs / 30% wants when income is known. */
    fun suggestBudgets(entries: List<Entry>, monthlyIncome: Long, today: LocalDate): Map<Category, Long> {
        val thisMonth = YearMonth.from(today)
        val firstMonth = entries.minOfOrNull { YearMonth.from(it.date) } ?: thisMonth
        // The first month is usually partial, so it only counts when there is nothing else.
        val months = (1L..6L).map(thisMonth::minusMonths).filter { it > firstMonth }.take(3)
            .ifEmpty { listOf(thisMonth.minusMonths(1)).filter { it == firstMonth } }
        val usual = Category.spending.associateWith { c ->
            median(months.map { m -> entries.filter { it.isSpending && it.category == c && YearMonth.from(it.date) == m }.sumOf { it.amount }.toDouble() })
        }.filterValues { it > 0 }
        if (usual.isEmpty()) {
            if (monthlyIncome <= 0) return emptyMap()
            val split = mapOf(
                Category.GROCERIES to 0.18, Category.BILLS to 0.10, Category.TRANSPORT to 0.10, Category.HOUSING to 0.12,
                Category.DINING to 0.12, Category.SHOPPING to 0.10, Category.FUN to 0.08
            )
            return split.mapValues { tidy(it.value * monthlyIncome) }
        }
        return usual.mapValues { (c, amount) ->
            val share = if (c.bucket == Bucket.NEEDS) 0.5 else 0.3
            val bucketTotal = usual.filterKeys { it.bucket == c.bucket }.values.sum()
            val scale = if (monthlyIncome > 0) minOf(1.0, share * monthlyIncome / bucketTotal) else 1.0
            tidy(amount * scale)
        }
    }

    private fun tidy(amount: Double): Long = maxOf(10_000L, (amount / 10_000).roundToLong() * 10_000)

    fun goal(target: Long, saved: Long, monthly: Long, today: LocalDate): GoalPlan {
        val left = target - saved
        if (left <= 0) return GoalPlan(0, YearMonth.from(today))
        if (monthly <= 0) return GoalPlan(null, null)
        val months = ceil(left.toDouble() / monthly).toLong().coerceAtMost(1200)
        return GoalPlan(months.toInt(), YearMonth.from(today).plusMonths(months - 1))
    }
}
