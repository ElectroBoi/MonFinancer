package com.monfinancer.data

import com.monfinancer.core.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.random.Random

/** Made-up records for trying the app. Offered in debug builds only. */
object SampleData {
    suspend fun load(store: MoneyStore, now: LocalDateTime) {
        store.eraseEverything()
        val dao = store.dao
        val today = now.toLocalDate()
        val random = Random(11)
        suspend fun add(date: LocalDate, hour: Int, amount: Long, name: String, category: Category, direction: Direction = Direction.OUT, card: String? = "4821") {
            val at = date.atTime(hour, random.nextInt(60))
            if (at < now) dao.insert(TransactionRow(amount = amount, direction = direction, merchant = name, category = category, at = at, source = Source.NOTIFICATION, cardLast4 = card))
        }
        for (m in 6L downTo 0L) {
            val month = today.withDayOfMonth(1).minusMonths(m)
            add(month, 8, 1_800_000, "Kost Melati", Category.HOUSING)
            add(month.withDayOfMonth(5), 9, 350_000, "Internet Rumah", Category.BILLS)
            add(month.withDayOfMonth(9), 7, 55_000, "Musik Premium", Category.FUN)
            add(month.withDayOfMonth(22), 10, 200_000, "PLN Token", Category.BILLS)
            add(month.withDayOfMonth(25), 6, 9_500_000, "Gaji PT Maju Jaya", Category.INCOME, Direction.IN, null)
        }
        for (d in 180L downTo 0L) {
            val date = today.minusDays(d)
            val weekend = date.dayOfWeek.value >= 6
            if (random.nextInt(10) < 7) add(date, 12, 18_000L + random.nextInt(14) * 1_000, "Warung Bu Sri", Category.DINING)
            if (weekend) add(date, 19, 60_000L + random.nextInt(60) * 1_000, listOf("Bakso Pak Min", "Kopi Kanan", "Resto Bahari").random(random), Category.DINING)
            if (!weekend) add(date, 8, 12_000L + random.nextInt(12) * 1_000, "Ojek Kilat", Category.TRANSPORT)
            if (date.dayOfWeek.value == 6) add(date, 10, 220_000L + random.nextInt(120) * 1_000, "Sinar Mart", Category.GROCERIES)
        }
        add(today.minusDays(3), 20, 285_000, "Resto Bahari", Category.DINING)
        add(today.minusDays(5), 20, 310_000, "Seafood 99", Category.DINING)
        store.settings.update {
            Settings(balance = 6_800_000, balanceAt = now, income = 9_500_000, payday = 25, buffer = 500_000, readAlerts = true, alertApps = setOf("com.example.bank"))
        }
        store.setBudgets(mapOf(Category.GROCERIES to 1_400_000, Category.DINING to 1_500_000, Category.TRANSPORT to 600_000, Category.FUN to 300_000))
        dao.upsert(GoalRow(name = "Emergency fund", target = 12_000_000, saved = 7_200_000, monthly = 1_000_000))
        val y = today.minusDays(1)
        suspend fun pay(amount: Long, name: String, category: Category, time: LocalTime) =
            dao.insert(TransactionRow(amount = amount, direction = Direction.OUT, merchant = name, category = category, at = y.atTime(time), source = Source.NOTIFICATION, cardLast4 = "4821"))
        suspend fun receipt(amount: Long, name: String, category: Category, time: LocalTime?) =
            store.addReceipt(ReceiptRow(total = amount, merchant = name, category = category, date = y, time = time, cardLast4 = null))
        pay(54_000, "KOPI KANAN JKT", Category.DINING, LocalTime.of(19, 43))
        receipt(54_000, "Kopi Kanan", Category.DINING, LocalTime.of(19, 42))
        pay(190_000, "SINAR MART 021", Category.GROCERIES, LocalTime.of(10, 20))
        receipt(187_500, "Sinar Mart", Category.GROCERIES, LocalTime.of(10, 16))
        receipt(32_000, "Toko Kue Ibu", Category.DINING, null)
    }
}
