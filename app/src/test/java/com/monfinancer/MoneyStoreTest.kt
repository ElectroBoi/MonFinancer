package com.monfinancer

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.monfinancer.core.*
import com.monfinancer.data.*
import com.monfinancer.ui.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoneyStoreTest {
    private val now = LocalDateTime.of(2026, 12, 19, 20, 0)
    private val bank = "com.example.bank"
    private lateinit var store: MoneyStore

    @Before fun open() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        store = MoneyStore(Room.inMemoryDatabaseBuilder(context, MoneyDatabase::class.java).build(), SettingsStore(context))
        store.settings.update { Settings(balance = 1_000_000, balanceAt = now.minusHours(2), readAlerts = true, alertApps = setOf(bank)) }
    }

    @After fun close() = store.db.close()

    private suspend fun overview() = Overview.from(
        Records(store.dao.transactions().first(), store.dao.receipts().first(), store.dao.rejected().first(), store.dao.budgets().first(), store.dao.goals().first()),
        store.settings.now, now
    )
    private suspend fun alert(text: String, at: LocalDateTime = now.minusMinutes(17), app: String = bank) = store.addAlert(app, "Bank", text, at)
    private val coffee = "Transaksi debit Rp 54.000 di KOPI KANAN JKT kartu **** 4821 berhasil"
    private val receipt = ReceiptRow(total = 54_000, merchant = "Kopi Kanan", category = Category.DINING, date = now.toLocalDate(), time = LocalTime.of(19, 42), cardLast4 = "4821")

    @Test fun `alert and receipt become one purchase, in either order`() = runBlocking {
        assertNull(store.addReceipt(receipt))
        assertEquals(946_000L, overview().balance)
        assertTrue(alert(coffee))
        val o = overview()
        assertEquals(1, o.linked.size); assertEquals(1, o.entries.size)
        assertEquals("Counted once", 946_000L, o.balance)
        assertEquals("Kopi Kanan", o.entries.single().merchant)
    }

    @Test fun `switch and app list are respected, repeats are skipped`() = runBlocking {
        assertFalse(alert(coffee, app = "com.example.chat"))
        assertTrue(alert(coffee)); assertFalse(alert(coffee, now.minusMinutes(16)))
        assertTrue("Same purchase later in the day", alert(coffee, now.minusMinutes(2)))
        store.settings.update { it.copy(readAlerts = false) }
        assertFalse(alert("Pembayaran Rp 9.000 di Kantin"))
        assertEquals(2, overview().entries.size)
    }

    @Test fun `separating stays separated, deleting a payment frees its receipt`() = runBlocking {
        alert(coffee); assertNotNull(store.addReceipt(receipt))
        val id = overview().linked.single().receipt.id
        store.unlink(id)
        alert("Pembayaran Rp 5.000 ke Parkir")
        assertTrue(overview().linked.isEmpty()); assertTrue(overview().toReview.isEmpty())
        store.link(id, overview().entries.first { it.amount == 54_000L && it.id.startsWith("t") }.id.drop(1).toLong())
        store.deleteTransaction(overview().linked.single().payment.id)
        assertEquals(id, overview().waiting.single().id)
    }

    @Test fun `auto link can be turned off`() = runBlocking {
        store.settings.update { it.copy(autoLink = false) }
        alert(coffee); assertNull(store.addReceipt(receipt))
        overview().let { assertEquals(1, it.toReview.size); assertEquals("Not counted twice while undecided", 946_000L, it.balance) }
        val pair = overview().toReview.single()
        store.reject(pair.receipt.id, pair.payment.id)
        assertEquals("Two purchases after all", 892_000L, overview().balance)
        store.undoReject(pair.receipt.id, pair.payment.id)
        store.setCash(overview().toReview.single().receipt.id, true)
        assertTrue(overview().toReview.isEmpty())
    }

    @Test fun `corrected category is remembered`() = runBlocking {
        store.save(TransactionRow(amount = 10_000, direction = Direction.OUT, merchant = "Zyxq", category = Category.FUN, at = now, source = Source.MANUAL), learn = true)
        alert("Pembayaran Rp 20.000 di ZYXQ")
        assertTrue(overview().entries.all { it.category == Category.FUN })
    }

    @Test fun `goals hold money back and erase clears everything`() = runBlocking {
        store.dao.upsert(GoalRow(name = "Trip", target = 5_000_000, saved = 0, monthly = 300_000))
        assertEquals(700_000L, overview().safe.amount)
        store.addToGoal(overview().goals.single().row.id, 100_000, now, recordPayment = true)
        overview().let { assertEquals(900_000L, it.balance); assertEquals(200_000L, it.safe.savings); assertEquals(0L, it.monthSpent); assertEquals(700_000L, it.safe.amount) }
        store.eraseEverything()
        overview().let { assertTrue(it.entries.isEmpty() && it.goals.isEmpty() && !it.settings.isSetUp && !it.settings.readAlerts) }
    }

    @Test fun `a brand new app has something to show`() {
        val o = Overview.from(Records(), Settings(), now)
        assertEquals(0L, o.balance); assertEquals(181, o.forecast.size); assertTrue(o.suggestedBudgets.isEmpty())
    }

    @Test fun `dates survive storage and csv is safe to open`() = runBlocking {
        val midnight = now.toLocalDate().atStartOfDay()
        store.save(TransactionRow(amount = 1, direction = Direction.OUT, merchant = "=A1+\"x\"", category = Category.OTHER, at = midnight, source = Source.MANUAL), false)
        assertEquals(midnight, overview().entries.single().at)
        assertTrue(MoneyViewModel.toCsv(overview().entries).contains("2026-12-19,00:00,OUT,1,\"'=A1+\"\"x\"\"\",\"Other\",MANUAL"))
    }
}
