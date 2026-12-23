package com.monfinancer.data

import androidx.room.withTransaction
import com.monfinancer.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth

/** Every change to the user's data goes through here. */
class MoneyStore(val db: MoneyDatabase, val settings: SettingsStore) {
    val dao = db.dao()
    private val lock = Mutex()
    private var classifier: CategoryClassifier? = null

    private suspend fun classifier(): CategoryClassifier =
        classifier ?: CategoryClassifier(dao.corrections().map { it.merchant to it.category }).also { classifier = it }

    suspend fun guessCategory(merchant: String): CategoryGuess = locked { classifier().guess(merchant) }

    /** Handles one notification. Returns false when it is switched off, not a payment, or a repeat. */
    suspend fun addAlert(app: String, title: String, body: String, at: LocalDateTime): Boolean = locked {
        val s = settings.now
        if (!s.readAlerts || app !in s.alertApps) return@locked false
        val alert = NotificationParser.parse(title, body) ?: return@locked false
        val hash = fingerprint("$app|$title|$body")
        if (dao.repeats(hash, at.minusMinutes(10)) > 0) return@locked false
        val category = when {
            alert.direction == Direction.IN -> Category.INCOME
            alert.merchant == null -> Category.OTHER
            else -> classifier().guess(alert.merchant!!).category.takeIf { it != Category.INCOME } ?: Category.OTHER
        }
        dao.insert(
            TransactionRow(
                amount = alert.amount, direction = alert.direction, merchant = alert.merchant.orEmpty(), category = category,
                at = at, source = Source.NOTIFICATION, cardLast4 = alert.cardLast4, alertHash = hash
            )
        )
        linkSureMatches()
        true
    }

    /** Adds or edits a hand-entered or bank transaction. [learn] is true when the user chose the category. */
    suspend fun save(row: TransactionRow, learn: Boolean) = locked {
        if (row.id == 0L) dao.insert(row) else dao.update(row)
        if (learn) learn(row.merchant, row.category)
        linkSureMatches()
    }

    suspend fun deleteTransaction(id: Long) = locked {
        db.withTransaction { dao.releaseReceipts(id); dao.deleteTransaction(id) }
    }

    /** Returns the transaction it was linked to, or null when it is waiting for a match. */
    suspend fun addReceipt(row: ReceiptRow): Long? = locked {
        val id = dao.insert(row)
        learn(row.merchant, row.category)
        linkSureMatches()
        dao.receipt(id)?.transactionId
    }

    suspend fun isAlreadySaved(total: Long, date: LocalDate, time: LocalTime?, merchant: String): Boolean =
        dao.sameReceipts(total, date).any { it.time == time && MerchantText.similarity(it.merchant, merchant) > 0.8 }

    suspend fun link(receiptId: Long, transactionId: Long) = locked { linkNow(receiptId, transactionId) }

    suspend fun reject(receiptId: Long, transactionId: Long) = locked { dao.insert(RejectedPair(receiptId, transactionId)) }

    suspend fun undoReject(receiptId: Long, transactionId: Long) = locked { dao.unreject(receiptId, transactionId) }

    /** Splits a linked pair and remembers not to join it again. */
    suspend fun unlink(receiptId: Long) = locked {
        val r = dao.receipt(receiptId) ?: return@locked
        db.withTransaction {
            r.transactionId?.let { dao.insert(RejectedPair(r.id, it)) }
            dao.update(r.copy(status = ReceiptStatus.WAITING, transactionId = null))
        }
    }

    /** [paidInCash] true: stop looking for a bank payment. False: look again. */
    suspend fun setCash(receiptId: Long, paidInCash: Boolean) = locked {
        val r = dao.receipt(receiptId) ?: return@locked
        if (r.status != ReceiptStatus.LINKED) dao.update(r.copy(status = if (paidInCash) ReceiptStatus.CASH else ReceiptStatus.WAITING))
        linkSureMatches()
    }

    suspend fun deleteReceipt(id: Long) = locked { dao.deleteReceipt(id) }

    suspend fun setBudgets(budgets: Map<Category, Long>) = locked {
        db.withTransaction { budgets.forEach { (c, v) -> if (v > 0) dao.upsert(BudgetRow(c, v)) else dao.deleteBudget(c) } }
    }

    /** [recordPayment] also takes the money out of the balance, for transfers no bank alert will report. */
    suspend fun addToGoal(goalId: Long, amount: Long, now: LocalDateTime, recordPayment: Boolean) = locked {
        val goal = dao.goal(goalId) ?: return@locked
        val month = YearMonth.from(now).toString()
        db.withTransaction {
            dao.upsert(goal.copy(saved = goal.saved + amount, addedMonth = month, added = amount + if (goal.addedMonth == month) goal.added else 0))
            if (recordPayment) dao.insert(
                TransactionRow(amount = amount, direction = Direction.OUT, merchant = goal.name, category = Category.SAVINGS, at = now, source = Source.MANUAL)
            )
        }
    }

    suspend fun eraseEverything() = locked {
        db.clearAllTables()
        classifier = null
        settings.update { Settings() }
    }

    private suspend fun learn(merchant: String, category: Category) {
        val key = MerchantText.normalize(merchant)
        if (key.isEmpty() || category == Category.OTHER) return
        val known = classifier()
        dao.upsert(CorrectionRow(key, category))
        known.learn(key, category)
    }

    private suspend fun linkSureMatches() {
        if (!settings.now.autoLink) return
        val receipts = dao.waitingReceipts()
        if (receipts.isEmpty()) return
        val payments = dao.unlinkedPayments(receipts.minOf { it.date }.minusDays(3).atStartOfDay())
        val rejected = dao.rejectedNow().mapTo(HashSet()) { it.receiptId to it.transactionId }
        ReceiptMatcher.match(receipts.map { it.toMatch() }, payments.map { it.toPayment() }, rejected)
            .filter { it.autoLink }.forEach { linkNow(it.receiptId, it.paymentId) }
    }

    private suspend fun linkNow(receiptId: Long, transactionId: Long) = db.withTransaction {
        val r = dao.receipt(receiptId) ?: return@withTransaction
        val t = dao.transaction(transactionId) ?: return@withTransaction
        // The bank amount is what left the account; the receipt knows the shop and category better.
        dao.update(t.copy(merchant = r.merchant.ifBlank { t.merchant }, category = r.category))
        dao.update(r.copy(status = ReceiptStatus.LINKED, transactionId = t.id))
    }

    private suspend fun <T> locked(block: suspend () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private fun fingerprint(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).take(12).joinToString("") { "%02x".format(it) }
}

fun ReceiptRow.toMatch() = ReceiptToMatch(id, total, merchant.ifBlank { null }, date, time, cardLast4)
fun TransactionRow.toPayment() = BankPayment(id, amount, merchant.ifBlank { null }, at, cardLast4)

fun TransactionRow.toEntry() = Entry("t$id", amount, direction, merchant.ifBlank { "Unknown" }, category, at, source)
fun ReceiptRow.toEntry() = Entry("r$id", total, Direction.OUT, merchant.ifBlank { "Receipt" }, category, date.atTime(time ?: LocalTime.NOON), Source.RECEIPT)
