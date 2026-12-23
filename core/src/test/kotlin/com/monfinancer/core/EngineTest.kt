package com.monfinancer.core

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import kotlin.random.Random

class EngineTest {
    private val today = LocalDate.of(2026, 12, 19)
    private var id = 0
    private fun out(date: LocalDate, amount: Long, name: String, c: Category = Category.DINING) =
        Entry("t${id++}", amount, Direction.OUT, name, c, date.atTime(12, 0))

    private val receipt = ReceiptToMatch(1, 54_000, "Kopi Kanan", today, LocalTime.of(19, 42), "4821")
    private fun pay(id: Long, amount: Long, name: String?, h: Int, m: Int, card: String? = "4821", day: LocalDate = today) =
        BankPayment(id, amount, name, day.atTime(h, m), card)

    @Test fun `names`() {
        assertEquals(1.0, MerchantText.similarity("Kopi Kanan", "KOPI KANAN JKT"), 0.0)
        assertTrue(MerchantText.similarity("Sinar Mart", "SINARMART 021") > 0.9)
        assertTrue(MerchantText.similarity("Kopi Kanan", "Apotek Sehat") < 0.4)
    }

    @Test fun `clear match links itself`() {
        val m = ReceiptMatcher.match(listOf(receipt), listOf(pay(9, 54_000, "KOPI KANAN JKT", 19, 43), pay(8, 54_000, "PARKIR", 8, 0))).single()
        assertEquals(9L, m.paymentId); assertTrue(m.autoLink); assertTrue(m.score.total > 0.95)
    }

    @Test fun `doubtful matches wait for the user`() {
        fun one(p: BankPayment) = ReceiptMatcher.match(listOf(receipt), listOf(p)).single()
        assertFalse(one(pay(9, 56_500, "KOPI KANAN", 19, 43)).autoLink)
        assertEquals(2_500L, one(pay(9, 56_500, "KOPI KANAN", 19, 43)).score.difference)
        assertFalse(one(pay(9, 54_000, null, 19, 43)).autoLink)
        assertFalse(one(pay(9, 54_000, "KOPI KANAN", 19, 43, card = "9999")).autoLink)
        assertTrue(ReceiptMatcher.match(listOf(receipt), listOf(pay(1, 54_000, "KOPI KANAN", 19, 43), pay(2, 54_000, "KOPI KANAN", 19, 44))).none { it.autoLink })
    }

    @Test fun `impossible or rejected pairs are not offered`() {
        assertTrue(ReceiptMatcher.match(listOf(receipt), listOf(pay(1, 50_000, "KOPI KANAN", 19, 43), pay(2, 90_000, "KOPI KANAN", 19, 43),
            pay(3, 54_000, "KOPI KANAN", 19, 43, day = today.minusDays(9)))).isEmpty())
        assertTrue(ReceiptMatcher.match(listOf(receipt), listOf(pay(9, 54_000, "KOPI KANAN", 19, 43)), setOf(1L to 9L)).isEmpty())
    }

    @Test fun `each payment is used once and pairing is optimal`() {
        val second = receipt.copy(id = 2, time = LocalTime.of(20, 30))
        val m = ReceiptMatcher.match(listOf(receipt, second), listOf(pay(5, 54_000, "KOPI KANAN", 20, 31), pay(6, 54_000, "KOPI KANAN", 19, 43)))
        assertEquals(mapOf(1L to 6L, 2L to 5L), m.associate { it.receiptId to it.paymentId })
        val r = Random(3)
        repeat(200) {
            val c = Array(4) { DoubleArray(5) { r.nextDouble() } }
            fun best(i: Int, used: Set<Int>): Double = if (i == 4) 0.0 else (0..4).filter { it !in used }.minOf { c[i][it] + best(i + 1, used + it) }
            assertEquals(best(0, emptySet()), ReceiptMatcher.assign(c).withIndex().sumOf { (i, j) -> c[i][j] }, 1e-9)
        }
    }

    @Test fun `categories learn from corrections`() {
        val c = CategoryClassifier()
        assertEquals(Category.DINING, c.guess("Kopi Kanan").category)
        assertEquals(Category.GROCERIES, c.guess("SINAR MART").category)
        assertEquals(Category.BILLS, c.guess("PLN TOKEN").category)
        assertEquals(Category.HEALTH, c.guess("APOTEK SEHAT").category)
        assertEquals(Category.OTHER, c.guess("Zyxq").category)
        c.learn("Zyxq Studio", Category.FUN)
        assertEquals(Category.FUN, c.guess("ZYXQ STUDIO JKT").category); assertEquals(Category.FUN, c.guess("Zyxq").category)
    }

    @Test fun `finds monthly rent but not frequent coffee`() {
        val rent = (0L..5L).map { out(LocalDate.of(2026, 7, 1).plusMonths(it), 2_500_000, "Kost Melati", Category.HOUSING) }
        val coffee = listOf(1, 3, 4, 9, 11, 12, 20, 21, 30, 33).map { out(today.minusDays(it.toLong()), 25_000, "Kopi Kanan") }
        val r = RecurringDetector.detect(rent + coffee, today).single()
        assertEquals("Kost Melati", r.name); assertEquals(LocalDate.of(2027, 1, 1), r.nextDue); assertEquals(6, r.times)
        assertEquals(3, r.dueUntil(LocalDate.of(2027, 3, 5)).size)
        assertTrue(RecurringDetector.detect(rent.take(3), today).isEmpty())
    }

    @Test fun `month end bills keep their day`() {
        val d = listOf(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 31))
        val r = RecurringDetector.detect(d.map { out(it, 100_000, "Internet Rumah") }, LocalDate.of(2027, 2, 3)).single()
        assertEquals(listOf(LocalDate.of(2027, 2, 28), LocalDate.of(2027, 3, 31)), r.dueUntil(LocalDate.of(2027, 4, 1)))
    }

    @Test fun `weekly pattern is learned and short history falls back`() {
        val r = Random(1)
        val x = (0 until 120).map { d -> (if (d % 7 >= 5) 300_000.0 else 80_000.0) + r.nextInt(20_000) }
        val f = SpendForecaster.forecast(x, 14)
        assertTrue(f.method.startsWith("Holt")); assertEquals(310_000.0, f.daily[(5 - 120 % 7 + 7) % 7], 30_000.0)
        assertEquals("Recent average", SpendForecaster.forecast(List(10) { 50_000.0 }, 5).method)
        assertEquals(0.0, SpendForecaster.forecast(emptyList(), 5).daily.sum(), 0.0)
    }

    @Test fun `one dear week does not become the new normal`() {
        val r = Random(4)
        val usual = List(120) { d -> (if (d % 7 == 5) 300_000.0 else 40_000.0) + r.nextInt(40_000) }
        val before = SpendForecaster.forecast(usual, 28).daily.sum()
        val after = SpendForecaster.forecast(usual.dropLast(7) + List(7) { 150_000.0 }, 28).daily.sum()
        assertTrue("$before -> $after", after < before * 1.3)
    }

    @Test fun `balance forecast includes events and an ordered range`() {
        val r = Random(2)
        val f = SpendForecaster.forecast(List(60) { 50_000.0 + r.nextInt(100_000) }, 30)
        val p = BalanceForecaster.project(5_000_000, today, f, listOf(CashEvent(today.plusDays(6), "Gaji", 9_000_000), CashEvent(today, "Listrik", -200_000)))
        assertEquals(31, p.size); assertEquals(5_000_000L, p[0].expected)
        assertTrue(p[1].expected < 4_800_000); assertTrue(p[6].expected > p[5].expected + 8_000_000)
        assertTrue(p.all { it.low <= it.expected && it.expected <= it.high })
        assertTrue(p[30].high - p[30].low > p[2].high - p[2].low)
    }

    @Test fun `safe to spend`() {
        val rent = (0L..3L).map { out(LocalDate.of(2026, 8, 22).plusMonths(it), 1_000_000, "Kost", Category.HOUSING) }
        val s = Planner.safeToSpend(6_800_000, RecurringDetector.detect(rent, today), 1_500_000, 500_000, today, 25)
        assertEquals(1_000_000L, s.billsDue); assertEquals(3_800_000L, s.amount); assertEquals(6, s.daysLeft)
        assertEquals(LocalDate.of(2027, 1, 25), Planner.nextPayday(LocalDate.of(2026, 12, 25), 25))
        assertEquals(LocalDate.of(2027, 2, 28), Planner.nextPayday(LocalDate.of(2027, 2, 3), 31))
        assertEquals(0L, Planner.safeToSpend(100, emptyList(), 0, 500, today, 25).amount)
    }

    @Test fun `unusual week, budgets and goals`() {
        val normal = (7..90).filter { it % 3 == 0 }.map { out(today.minusDays(it.toLong()), 50_000L + it * 100, "Kopi") }
        assertTrue(Planner.unusual(normal + out(today, 100_000, "Kopi"), today).isEmpty())
        val u = Planner.unusual(normal + out(today.minusDays(1), 600_000, "Resto"), today).single()
        assertEquals(Category.DINING, u.category); assertTrue(u.times > 3)
        assertTrue(Planner.suggestBudgets(normal, 0, today).getValue(Category.DINING) in 400_000..700_000)
        assertTrue(Planner.suggestBudgets(normal, 1_000_000, today).getValue(Category.DINING) <= 300_000)
        val g = Planner.goal(12_000_000, 7_200_000, 1_500_000, today)
        assertEquals(4, g.monthsLeft); assertEquals("2027-03", g.finish.toString())
        assertNull(Planner.goal(10, 0, 0, today).monthsLeft)
    }
}
