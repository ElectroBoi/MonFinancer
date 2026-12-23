package com.monfinancer.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.monfinancer.MonFinancerApp
import com.monfinancer.core.*
import com.monfinancer.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

sealed interface ScanState {
    data object Ready : ScanState
    data object Reading : ScanState
    data class Review(val fields: ReceiptFields, val category: Category) : ScanState
    data class Failed(val message: String) : ScanState
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class MoneyViewModel(app: Application) : AndroidViewModel(app) {
    private val money = app as MonFinancerApp
    val store = money.store
    private val clock = MutableStateFlow(LocalDateTime.now())

    /** Null only until the first read from storage finishes. */
    val overview: StateFlow<Overview?> = combine(
        combine(store.dao.transactions(), store.dao.receipts(), store.dao.rejected(), store.dao.budgets(), store.dao.goals(), ::Records),
        store.settings.flow, clock
    ) { records, settings, now -> Triple(records, settings, now) }
        .mapLatest { (records, settings, now) -> Overview.from(records, settings, now) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val scan = MutableStateFlow<ScanState>(ScanState.Ready)
    private val messages = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.BUFFERED)
    val message: Flow<String> = messages.receiveAsFlow()

    fun refreshDate() { clock.value = LocalDateTime.now() }
    fun say(text: String) { messages.trySend(text) }
    fun act(done: String? = null, block: suspend MoneyStore.() -> Unit) {
        viewModelScope.launch {
            try {
                store.block()
                done?.let(::say)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("That did not work. Nothing was changed.")
            }
        }
    }

    fun changeSettings(change: (Settings) -> Settings) = store.settings.update(change)

    fun setReadAlerts(on: Boolean) {
        changeSettings { it.copy(readAlerts = on) }
        BankAlertService.apply(money, on)
    }

    /** [cleanUp] removes the photo the app took, whether or not reading worked. */
    fun readReceipt(photo: Uri, cleanUp: () -> Unit) {
        scan.value = ScanState.Reading
        viewModelScope.launch {
            try {
                val fields = money.receiptReader.read(photo)
                scan.value = if (fields.total == null && fields.merchant == null && fields.date == null) {
                    ScanState.Failed("No receipt text found. Try again with the receipt flat, close up and well lit.")
                } else {
                    ScanState.Review(fields, fields.merchant?.let { store.guessCategory(it.value).category }?.takeIf { it.countsAsSpending } ?: Category.OTHER)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                scan.value = ScanState.Failed("This photo could not be read. Try another one.")
            } finally {
                cleanUp()
            }
        }
    }

    fun saveReceipt(total: Long, merchant: String, category: Category, date: LocalDate, time: LocalTime?, card: String?, saved: () -> Unit) = act {
        if (isAlreadySaved(total, date, time, merchant)) {
            say("This receipt is already saved.")
        } else {
            val linkedTo = addReceipt(ReceiptRow(total = total, merchant = merchant, category = category, date = date, time = time, cardLast4 = card))
            say(if (linkedTo != null) "Saved and linked to your bank payment." else "Saved. Waiting for a matching bank payment.")
            scan.value = ScanState.Ready
            saved()
        }
    }

    /** Uses the time now for today's entries so that they count against the current balance. */
    fun timeFor(date: LocalDate, previous: LocalDateTime?): LocalDateTime = when {
        previous != null && previous.toLocalDate() == date -> previous
        date == LocalDate.now() -> LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS)
        else -> date.atTime(12, 0)
    }

    fun export(target: Uri) = viewModelScope.launch {
        val rows = overview.value?.entries.orEmpty()
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                money.contentResolver.openOutputStream(target, "wt")!!.bufferedWriter().use { it.write(toCsv(rows)) }
            }.isSuccess
        }
        say(if (ok) "Exported ${rows.size} records." else "The file could not be written.")
    }

    companion object {
        fun toCsv(rows: List<Entry>): String = buildString {
            append("date,time,direction,amount_idr,merchant,category,source\r\n")
            rows.forEach { e ->
                // A leading quote stops spreadsheets from running a merchant name as a formula.
                val name = if (e.merchant.firstOrNull() in listOf('=', '+', '-', '@', '\t')) "'" + e.merchant else e.merchant
                append("${e.date},${e.at.toLocalTime().truncatedTo(ChronoUnit.MINUTES)},${e.direction},${e.amount},\"${name.replace("\"", "\"\"")}\",\"${e.category.label}\",${e.source}\r\n")
            }
        }
    }
}
