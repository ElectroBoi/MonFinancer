package com.monfinancer.data

import android.content.Context
import androidx.room.*
import com.monfinancer.core.*
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

@Entity(tableName = "transactions", indices = [Index("at"), Index("alertHash")])
data class TransactionRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Long,
    val direction: Direction,
    val merchant: String,
    val category: Category,
    val at: LocalDateTime,
    val source: Source,
    val cardLast4: String? = null,
    /** Fingerprint of the alert, kept only to skip repeats. The alert text itself is never stored. */
    val alertHash: String? = null
)

enum class ReceiptStatus { WAITING, LINKED, CASH }

@Entity(tableName = "receipts", indices = [Index("transactionId"), Index("status")])
data class ReceiptRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val total: Long,
    val merchant: String,
    val category: Category,
    val date: LocalDate,
    val time: LocalTime?,
    val cardLast4: String?,
    val status: ReceiptStatus = ReceiptStatus.WAITING,
    val transactionId: Long? = null
)

@Entity(tableName = "rejected_pairs", primaryKeys = ["receiptId", "transactionId"])
data class RejectedPair(val receiptId: Long, val transactionId: Long)

@Entity(tableName = "corrections")
data class CorrectionRow(@PrimaryKey val merchant: String, val category: Category)

@Entity(tableName = "budgets")
data class BudgetRow(@PrimaryKey val category: Category, val monthly: Long)

@Entity(tableName = "goals")
data class GoalRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val target: Long,
    val saved: Long,
    val monthly: Long,
    /** How much was put aside in [addedMonth] ("2026-12"). */
    val addedMonth: String = "",
    val added: Long = 0
)

class Converters {
    @TypeConverter fun dateTime(v: LocalDateTime?): String? = v?.format(DATE_TIME)
    @TypeConverter fun toDateTime(v: String?): LocalDateTime? = v?.let { LocalDateTime.parse(it, DATE_TIME) }
    @TypeConverter fun date(v: LocalDate?): String? = v?.toString()
    @TypeConverter fun toDate(v: String?): LocalDate? = v?.let(LocalDate::parse)
    @TypeConverter fun time(v: LocalTime?): String? = v?.toString()
    @TypeConverter fun toTime(v: String?): LocalTime? = v?.let(LocalTime::parse)

    private companion object {
        /** Fixed width, so text order in SQL is time order. */
        val DATE_TIME: java.time.format.DateTimeFormatter = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    }
}

@Dao
interface MoneyDao {
    @Query("SELECT * FROM transactions ORDER BY at DESC, id DESC") fun transactions(): Flow<List<TransactionRow>>
    @Query("SELECT * FROM transactions WHERE id = :id") suspend fun transaction(id: Long): TransactionRow?
    @Query("SELECT COUNT(*) FROM transactions WHERE alertHash = :hash AND at >= :since") suspend fun repeats(hash: String, since: LocalDateTime): Int
    @Query("SELECT * FROM transactions WHERE direction = 'OUT' AND at >= :since AND id NOT IN (SELECT transactionId FROM receipts WHERE transactionId IS NOT NULL)")
    suspend fun unlinkedPayments(since: LocalDateTime): List<TransactionRow>
    @Insert suspend fun insert(row: TransactionRow): Long
    @Update suspend fun update(row: TransactionRow)
    @Query("DELETE FROM transactions WHERE id = :id") suspend fun deleteTransaction(id: Long)

    @Query("SELECT * FROM receipts ORDER BY date DESC, id DESC") fun receipts(): Flow<List<ReceiptRow>>
    @Query("SELECT * FROM receipts WHERE status = 'WAITING'") suspend fun waitingReceipts(): List<ReceiptRow>
    @Query("SELECT * FROM receipts WHERE id = :id") suspend fun receipt(id: Long): ReceiptRow?
    @Query("SELECT * FROM receipts WHERE total = :total AND date = :date") suspend fun sameReceipts(total: Long, date: LocalDate): List<ReceiptRow>
    @Insert suspend fun insert(row: ReceiptRow): Long
    @Update suspend fun update(row: ReceiptRow)
    @Query("UPDATE receipts SET status = 'WAITING', transactionId = NULL WHERE transactionId = :id") suspend fun releaseReceipts(id: Long)
    @Query("DELETE FROM receipts WHERE id = :id") suspend fun deleteReceipt(id: Long)

    @Query("SELECT * FROM rejected_pairs") fun rejected(): Flow<List<RejectedPair>>
    @Query("SELECT * FROM rejected_pairs") suspend fun rejectedNow(): List<RejectedPair>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insert(row: RejectedPair)
    @Query("DELETE FROM rejected_pairs WHERE receiptId = :receipt AND transactionId = :transaction") suspend fun unreject(receipt: Long, transaction: Long)

    @Query("SELECT * FROM corrections") suspend fun corrections(): List<CorrectionRow>
    @Upsert suspend fun upsert(row: CorrectionRow)

    @Query("SELECT * FROM budgets") fun budgets(): Flow<List<BudgetRow>>
    @Upsert suspend fun upsert(row: BudgetRow)
    @Query("DELETE FROM budgets WHERE category = :category") suspend fun deleteBudget(category: Category)

    @Query("SELECT * FROM goals ORDER BY id") fun goals(): Flow<List<GoalRow>>
    @Query("SELECT * FROM goals WHERE id = :id") suspend fun goal(id: Long): GoalRow?
    @Upsert suspend fun upsert(row: GoalRow)
    @Query("DELETE FROM goals WHERE id = :id") suspend fun deleteGoal(id: Long)
}

@Database(
    entities = [TransactionRow::class, ReceiptRow::class, RejectedPair::class, CorrectionRow::class, BudgetRow::class, GoalRow::class],
    version = 1
)
@TypeConverters(Converters::class)
abstract class MoneyDatabase : RoomDatabase() {
    abstract fun dao(): MoneyDao

    companion object {
        fun open(context: Context): MoneyDatabase =
            Room.databaseBuilder(context, MoneyDatabase::class.java, "money.db").build()
    }
}
