package com.monfinancer.core

import kotlin.math.abs

internal fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val s = values.sorted()
    return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
}

internal fun medianAbsoluteDeviation(values: List<Double>): Double {
    val m = median(values)
    return median(values.map { abs(it - m) })
}

internal fun quantile(sorted: DoubleArray, q: Double): Double {
    if (sorted.isEmpty()) return 0.0
    val pos = q * (sorted.size - 1)
    val lo = pos.toInt()
    val hi = minOf(lo + 1, sorted.size - 1)
    return sorted[lo] + (sorted[hi] - sorted[lo]) * (pos - lo)
}
