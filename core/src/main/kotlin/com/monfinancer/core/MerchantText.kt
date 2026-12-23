package com.monfinancer.core

import kotlin.math.max
import kotlin.math.min

/** Cleans and compares merchant names, which banks shorten and decorate differently from receipts. */
object MerchantText {
    private val NOISE = setOf(
        "pt", "cv", "tbk", "ud", "toko", "id", "idn", "indonesia", "jkt", "jakarta", "bdg", "bandung", "sby",
        "surabaya", "jaksel", "jakbar", "jakpus", "jaktim", "jakut", "tangerang", "bekasi", "depok", "bogor",
        "qris", "edc", "pos", "outlet", "cabang", "store"
    )

    fun normalize(name: String): String {
        val tokens = name.lowercase()
            .replace(Regex("""[^\p{L}\p{Nd}]+"""), " ").trim()
            .split(' ').filter { it.isNotEmpty() }
        val kept = tokens.filter { t -> t !in NOISE && t.any(Char::isLetter) }
        return (kept.ifEmpty { tokens }).joinToString(" ")
    }

    /** 0 = unrelated, 1 = same name. */
    fun similarity(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        // Unrelated names already score about 0.5 on raw Jaro-Winkler, so stretch the useful range.
        val spelling = ((jaroWinkler(x.replace(" ", ""), y.replace(" ", "")) - 0.6) / 0.4).coerceIn(0.0, 1.0)
        val tx = x.split(' ').toSet()
        val ty = y.split(' ').toSet()
        val smaller = if (tx.size <= ty.size) tx else ty
        val sharedLetters = (tx intersect ty).sumOf { it.length }
        val contained = if (sharedLetters >= 4) 0.95 * sharedLetters / smaller.sumOf { it.length } else 0.0
        return max(spelling, contained)
    }

    fun jaroWinkler(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val window = max(0, max(a.length, b.length) / 2 - 1)
        val hitA = BooleanArray(a.length)
        val hitB = BooleanArray(b.length)
        var matches = 0
        for (i in a.indices) {
            for (j in max(0, i - window)..min(b.lastIndex, i + window)) {
                if (!hitB[j] && a[i] == b[j]) {
                    hitA[i] = true; hitB[j] = true; matches++
                    break
                }
            }
        }
        if (matches == 0) return 0.0
        val seqA = a.filterIndexed { i, _ -> hitA[i] }
        val seqB = b.filterIndexed { i, _ -> hitB[i] }
        val transpositions = seqA.indices.count { seqA[it] != seqB[it] } / 2.0
        val m = matches.toDouble()
        val jaro = (m / a.length + m / b.length + (m - transpositions) / m) / 3
        val prefix = a.zip(b).takeWhile { it.first == it.second }.size.coerceAtMost(4)
        return jaro + prefix * 0.1 * (1 - jaro)
    }
}
