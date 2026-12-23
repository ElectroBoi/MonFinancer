package com.monfinancer.core

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.exp

data class ReceiptToMatch(
    val id: Long,
    val total: Long,
    val merchant: String?,
    val date: LocalDate,
    val time: LocalTime?,
    val cardLast4: String?
)

data class BankPayment(val id: Long, val amount: Long, val merchant: String?, val at: LocalDateTime, val cardLast4: String?)

data class MatchScore(
    val total: Double,
    val amount: Double,
    val time: Double,
    /** Null when one side does not state it; its weight is shared among the known signals. */
    val merchant: Double?,
    val card: Double?,
    /** Bank amount minus receipt total. */
    val difference: Long
)

data class Match(val receiptId: Long, val paymentId: Long, val score: MatchScore, val autoLink: Boolean)

/** Scores every receipt against every bank payment, then pairs them one-to-one for the best overall fit. */
object ReceiptMatcher {
    const val AUTO_LINK = 0.90
    const val REVIEW = 0.55
    private const val W_AMOUNT = 0.45
    private const val W_TIME = 0.25
    private const val W_MERCHANT = 0.20
    private const val W_CARD = 0.10
    private const val TIME_SPREAD_MINUTES = 45.0

    /** Null when the two cannot be the same purchase. */
    fun score(receipt: ReceiptToMatch, payment: BankPayment): MatchScore? {
        val difference = payment.amount - receipt.total
        val feeLimit = maxOf(2_500L, receipt.total * 3 / 100).coerceAtMost(10_000L)
        val amount = when {
            difference == 0L -> 1.0
            difference in 1..feeLimit && difference < receipt.total / 4 -> 0.5
            else -> return null
        }
        val days = abs(ChronoUnit.DAYS.between(receipt.date, payment.at.toLocalDate()))
        if (days > 3) return null
        val byDay = when (days) { 0L -> 0.7; 1L -> 0.4; else -> 0.15 }
        val time = if (receipt.time == null) byDay else {
            val gap = abs(Duration.between(receipt.date.atTime(receipt.time), payment.at).seconds) / 60.0
            maxOf(exp(-(gap * gap) / (2 * TIME_SPREAD_MINUTES * TIME_SPREAD_MINUTES)), byDay * 0.6)
        }
        val merchant = if (receipt.merchant.isNullOrBlank() || payment.merchant.isNullOrBlank()) null
        else MerchantText.similarity(receipt.merchant, payment.merchant)
        val card = if (receipt.cardLast4 == null || payment.cardLast4 == null) null
        else if (receipt.cardLast4 == payment.cardLast4) 1.0 else 0.0

        var sum = W_AMOUNT * amount + W_TIME * time
        var weight = W_AMOUNT + W_TIME
        if (merchant != null) { sum += W_MERCHANT * merchant; weight += W_MERCHANT }
        if (card != null) { sum += W_CARD * card; weight += W_CARD }
        var total = sum / weight
        // Never link silently on thin or conflicting evidence.
        if (merchant == null || merchant < 0.5 || amount < 1.0) total = minOf(total, AUTO_LINK - 0.01)
        if (card == 0.0) total = minOf(total, 0.70)
        return MatchScore(total, amount, time, merchant, card, difference)
    }

    fun match(
        receipts: List<ReceiptToMatch>,
        payments: List<BankPayment>,
        rejected: Set<Pair<Long, Long>> = emptySet()
    ): List<Match> {
        if (receipts.isEmpty() || payments.isEmpty()) return emptyList()
        val scores = receipts.map { r ->
            payments.map { p -> if (r.id to p.id in rejected) null else score(r, p)?.takeIf { it.total >= REVIEW } }
        }
        // One private "stay unmatched" column per receipt keeps the problem solvable and rows <= columns.
        val columns = payments.size + receipts.size
        val cost = Array(receipts.size) { i ->
            DoubleArray(columns) { j -> if (j < payments.size) scores[i][j]?.let { 1 - it.total } ?: 10.0 else 1.0 }
        }
        return assign(cost).withIndex().mapNotNull { (i, j) ->
            val s = scores[i].getOrNull(j) ?: return@mapNotNull null
            val rivals = scores[i].filterIndexed { k, _ -> k != j } + scores.filterIndexed { k, _ -> k != i }.map { it[j] }
            val ambiguous = rivals.any { it != null && it.total > s.total - 0.05 }
            Match(receipts[i].id, payments[j].id, s, s.total >= AUTO_LINK && !ambiguous)
        }.sortedByDescending { it.score.total }
    }

    /** Hungarian algorithm (minimum cost, rows <= columns). Returns the chosen column for each row. */
    internal fun assign(cost: Array<DoubleArray>): IntArray {
        val n = cost.size
        val m = cost[0].size
        val u = DoubleArray(n + 1)
        val v = DoubleArray(m + 1)
        val rowOf = IntArray(m + 1)
        val way = IntArray(m + 1)
        for (i in 1..n) {
            rowOf[0] = i
            var j0 = 0
            val best = DoubleArray(m + 1) { Double.POSITIVE_INFINITY }
            val used = BooleanArray(m + 1)
            do {
                used[j0] = true
                val i0 = rowOf[j0]
                var delta = Double.POSITIVE_INFINITY
                var j1 = 0
                for (j in 1..m) if (!used[j]) {
                    val reduced = cost[i0 - 1][j - 1] - u[i0] - v[j]
                    if (reduced < best[j]) { best[j] = reduced; way[j] = j0 }
                    if (best[j] < delta) { delta = best[j]; j1 = j }
                }
                for (j in 0..m) if (used[j]) { u[rowOf[j]] += delta; v[j] -= delta } else best[j] -= delta
                j0 = j1
            } while (rowOf[j0] != 0)
            do { val j1 = way[j0]; rowOf[j0] = rowOf[j1]; j0 = j1 } while (j0 != 0)
        }
        val result = IntArray(n) { -1 }
        for (j in 1..m) if (rowOf[j] > 0) result[rowOf[j] - 1] = j - 1
        return result
    }
}
