package com.monfinancer.ui

import com.monfinancer.core.*
import com.monfinancer.data.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

data class Records(
    val transactions: List<TransactionRow> = emptyList(),
    val receipts: List<ReceiptRow> = emptyList(),
    val rejected: List<RejectedPair> = emptyList(),
    val budgets: List<BudgetRow> = emptyList(),
    val goals: List<GoalRow> = emptyList()
)

data class BudgetStatus(val category: Category, val spent: Long, val limit: Long)
data class GoalStatus(val row: GoalRow, val plan: GoalPlan)
data class PairToReview(val receipt: ReceiptRow, val payment: TransactionRow, val score: MatchScore)
data class LinkedPair(val receipt: ReceiptRow, val payment: TransactionRow)

/** Everything the screens show, worked out in one place from the stored records. */
data class Overview(
    val settings: Settings,
    val now: LocalDateTime,
    val entries: List<Entry>,
    val balance: Long,
    val safe: SafeToSpend,
    val monthSpent: Long,
    val spentBy: Map<Category, Long>,
    val monthExpected: Long,
    val monthBudget: Long,
    val budgets: List<BudgetStatus>,
    val suggestedBudgets: Map<Category, Long>,
    val unusual: List<UnusualSpending>,
    val recurring: List<RecurringPayment>,
    val forecast: List<BalancePoint>,
    val forecastMethod: String,
    val goals: List<GoalStatus>,
    val toReview: List<PairToReview>,
    val waiting: List<ReceiptRow>,
    val linked: List<LinkedPair>,
    val paymentsWithoutReceipt: Int,
    val transactions: Map<Long, TransactionRow>
) {
    val today: LocalDate get() = now.toLocalDate()

    companion object {
        const val HORIZON = 180

        fun from(records: Records, settings: Settings, now: LocalDateTime): Overview {
            val today = now.toLocalDate()
            val month = YearMonth.from(today)
            val byId = records.transactions.associateBy { it.id }
            val waiting = records.receipts.filter { it.status == ReceiptStatus.WAITING }
            val taken = records.receipts.mapNotNullTo(HashSet()) { it.transactionId }
            val free = records.transactions.filter { it.direction == Direction.OUT && it.id !in taken }
            val receiptById = waiting.associateBy { it.id }
            val pairs = ReceiptMatcher.match(
                waiting.map { it.toMatch() }, free.filter { p -> waiting.any { kotlin.math.abs(it.date.toEpochDay() - p.at.toLocalDate().toEpochDay()) <= 3 } }.map { it.toPayment() },
                records.rejected.mapTo(HashSet()) { it.receiptId to it.transactionId }
            ).map { PairToReview(receiptById.getValue(it.receiptId), byId.getValue(it.paymentId), it.score) }
            val paired = pairs.mapTo(HashSet()) { it.receipt.id }

            // A linked receipt describes a bank payment that is already counted. So, most likely, does one with a
            // possible match, so it counts on its own only if the user says the two are different.
            val entries = (records.transactions.map { it.toEntry() } +
                records.receipts.filter { it.status != ReceiptStatus.LINKED && it.id !in paired }.map { it.toEntry() }).sortedByDescending { it.at }

            val since = settings.balanceAt
            val balance = settings.balance + if (since == null) 0 else entries.filter { it.at > since }
                .sumOf { if (it.direction == Direction.IN) it.amount else -it.amount }

            fun remainingThisMonth(g: GoalRow): Long {
                val added = if (g.addedMonth == month.toString()) g.added else 0
                return minOf(g.monthly - added, g.target - g.saved).coerceAtLeast(0)
            }
            val saving = records.goals.sumOf(::remainingThisMonth)
            // Goals already set money aside, so a repeating savings transfer must not be reserved twice.
            val recurring = RecurringDetector.detect(entries, today)
                .filterNot { it.category == Category.SAVINGS && records.goals.any { g -> g.monthly > 0 } }
            val safe = Planner.safeToSpend(balance, recurring, saving, settings.buffer, today, settings.payday)

            val everyday = Planner.dailySpending(entries, recurring, today)
            val spend = SpendForecaster.forecast(everyday, HORIZON)
            val end = today.plusDays(HORIZON.toLong())
            val events = buildList {
                recurring.forEach { r ->
                    r.dueUntil(end).forEach { add(CashEvent(it, r.name, if (r.direction == Direction.IN) r.amount else -r.amount)) }
                }
                val paydays = generateSequence(Planner.nextPayday(today, settings.payday)) { Planner.nextPayday(it, settings.payday) }
                    .takeWhile { it <= end }.toList()
                if (settings.income > 0 && recurring.none { it.direction == Direction.IN && it.amount * 2 >= settings.income }) {
                    paydays.forEach { add(CashEvent(it, "Income", settings.income)) }
                }
                records.goals.forEach { g ->
                    var left = g.target - g.saved - remainingThisMonth(g)
                    if (remainingThisMonth(g) > 0) add(CashEvent(today, g.name, -remainingThisMonth(g)))
                    paydays.filter { YearMonth.from(it) > month }.forEach { d ->
                        val amount = minOf(g.monthly, left)
                        if (amount > 0) { add(CashEvent(d, g.name, -amount)); left -= amount }
                    }
                }
            }

            val spentBy = entries.filter { it.isSpending && YearMonth.from(it.date) == month && it.date <= today }
                .groupBy { it.category }.mapValues { (_, l) -> l.sumOf { it.amount } }
            val monthSpent = spentBy.values.sum()
            val daysAfterToday = month.lengthOfMonth() - today.dayOfMonth
            val billsLeft = recurring.filter { it.direction == Direction.OUT && it.category.countsAsSpending }
                .sumOf { r -> r.amount * r.dueUntil(month.atEndOfMonth()).size }

            return Overview(
                settings = settings, now = now, entries = entries, balance = balance, safe = safe,
                monthSpent = monthSpent, spentBy = spentBy.toSortedMap(),
                monthExpected = monthSpent + spend.daily.take(daysAfterToday).sum().toLong() + billsLeft,
                monthBudget = records.budgets.sumOf { it.monthly },
                budgets = records.budgets.map { BudgetStatus(it.category, spentBy[it.category] ?: 0, it.monthly) }.sortedBy { it.category },
                suggestedBudgets = Planner.suggestBudgets(entries, settings.income, today),
                unusual = Planner.unusual(entries, today),
                recurring = recurring,
                forecast = BalanceForecaster.project(balance, today, spend, events), forecastMethod = spend.method,
                goals = records.goals.map { GoalStatus(it, Planner.goal(it.target, it.saved, it.monthly, today)) },
                toReview = pairs, waiting = waiting.filter { it.id !in paired },
                linked = records.receipts.mapNotNull { r -> byId[r.transactionId]?.let { LinkedPair(r, it) } },
                paymentsWithoutReceipt = free.count { it.source == Source.NOTIFICATION && YearMonth.from(it.at) == month },
                transactions = byId
            )
        }
    }
}
