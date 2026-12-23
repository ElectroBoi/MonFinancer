package com.monfinancer.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.random.Random

/** Expected everyday spending per day, plus simulated paths used for the likely range. */
class SpendForecast(val daily: DoubleArray, internal val paths: List<DoubleArray>, val method: String)

/**
 * Holt-Winters smoothing with a weekly pattern, used only when it clearly beats a plain average on held-out days.
 * It has no trend term: spending has no lasting slope, and following one doubles a forecast after a single dear week.
 */
object SpendForecaster {
    private const val WEEK = 7
    private const val PATHS = 300

    fun forecast(history: List<Double>, days: Int, seed: Int = 7): SpendForecast {
        if (history.isEmpty()) return SpendForecast(DoubleArray(days), emptyList(), "No history yet")
        val series = tame(history)
        val model: Model
        val method: String
        if (series.size >= 42 && beatsAverage(series)) {
            model = HoltWinters.fit(series); method = "Holt-Winters, weekly pattern"
        } else {
            model = Average(series.takeLast(56)); method = "Recent average"
        }
        val expected = DoubleArray(days) { model.ahead(it + 1).coerceAtLeast(0.0) }
        val random = Random(seed)
        val noise = model.residuals
        val paths = List(PATHS) {
            // One draw per path for "is this a dear or cheap month", so long horizons do not look too certain.
            val drift = 1 + 0.10 * (random.nextDouble() + random.nextDouble() + random.nextDouble() - 1.5) * 2
            DoubleArray(days) { d -> (expected[d] * drift + noise[random.nextInt(noise.size)]).coerceAtLeast(-expected[d]) }
        }
        return SpendForecast(expected, paths, method)
    }

    /** Caps one-off spikes (a new phone, a deposit) so they do not become the new normal. */
    private fun tame(x: List<Double>): List<Double> {
        val positive = x.filter { it > 0 }.sorted().toDoubleArray()
        if (positive.size < 8) return x
        val cap = quantile(positive, 0.9) * 2
        return x.map { minOf(it, cap) }
    }

    private fun beatsAverage(x: List<Double>): Boolean {
        var smart = 0.0
        var plain = 0.0
        for (back in listOf(21, 14, 7)) {
            val train = x.dropLast(back)
            val test = x.subList(train.size, train.size + 7)
            val hw = HoltWinters.fit(train)
            val avg = Average(train.takeLast(56))
            test.forEachIndexed { i, actual ->
                smart += abs(actual - hw.ahead(i + 1).coerceAtLeast(0.0))
                plain += abs(actual - avg.ahead(i + 1))
            }
        }
        return smart < plain * 0.97
    }

    private interface Model {
        val residuals: List<Double>
        fun ahead(step: Int): Double
    }

    private class Average(x: List<Double>) : Model {
        private val mean = x.average()
        override val residuals = x.map { it - mean }
        override fun ahead(step: Int) = mean
    }

    private class HoltWinters(
        private val level: Double, private val season: DoubleArray,
        private val next: Int, override val residuals: List<Double>, private val error: Double
    ) : Model {
        override fun ahead(step: Int) = level + season[(next + step - 1) % WEEK]

        companion object {
            private val LEVEL = listOf(0.02, 0.05, 0.1, 0.2)
            private val SEASON = listOf(0.05, 0.1, 0.3)

            fun fit(x: List<Double>): HoltWinters =
                LEVEL.flatMap { a -> SEASON.map { g -> run(x, a, g) } }.minBy { it.error }

            private fun run(x: List<Double>, alpha: Double, gamma: Double): HoltWinters {
                val warm = x.take(2 * WEEK)
                var level = warm.average()
                val season = DoubleArray(WEEK) { d -> (warm[d] + warm[d + WEEK]) / 2 - level }
                val residuals = ArrayList<Double>(x.size)
                for (t in 2 * WEEK until x.size) {
                    val s = season[t % WEEK]
                    residuals += x[t] - (level + s)
                    level += alpha * (x[t] - s - level)
                    season[t % WEEK] = gamma * (x[t] - level) + (1 - gamma) * s
                }
                return HoltWinters(level, season, x.size % WEEK, residuals, residuals.sumOf { it * it })
            }
        }
    }
}

data class BalancePoint(val date: LocalDate, val low: Long, val expected: Long, val high: Long)

data class CashEvent(val date: LocalDate, val name: String, /** Negative for money out. */ val amount: Long)

object BalanceForecaster {
    /** Point 0 is today's balance; each later point is the end of that day. */
    fun project(balance: Long, today: LocalDate, spend: SpendForecast, events: List<CashEvent>): List<BalancePoint> {
        val days = spend.daily.size
        val byDay = DoubleArray(days + 1)
        events.forEach { e ->
            val i = ChronoUnit.DAYS.between(today, e.date).toInt()
            // Something still due today is paid before tomorrow's point.
            if (i in 0..days) byDay[maxOf(i, minOf(1, days))] += e.amount.toDouble()
        }
        val sums = DoubleArray(spend.paths.size)
        var expected = balance.toDouble()
        var fixed = balance.toDouble()
        val out = ArrayList<BalancePoint>(days + 1)
        out += BalancePoint(today, balance, balance, balance)
        for (d in 1..days) {
            fixed += byDay[d]
            expected += byDay[d] - spend.daily[d - 1]
            for (p in sums.indices) sums[p] += spend.paths[p][d - 1]
            val sorted = sums.sortedArray()
            val low = if (sorted.isEmpty()) expected else minOf(expected, fixed - quantile(sorted, 0.9))
            val high = if (sorted.isEmpty()) expected else maxOf(expected, fixed - quantile(sorted, 0.1))
            out += BalancePoint(today.plusDays(d.toLong()), low.roundToLong(), expected.roundToLong(), high.roundToLong())
        }
        return out
    }
}
