package com.monfinancer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monfinancer.core.*
import com.monfinancer.data.TransactionRow

@Composable
fun HomeScreen(o: Overview, go: (Tab) -> Unit, onSetUp: () -> Unit, onAll: () -> Unit, onAdd: () -> Unit, onEntry: (Entry) -> Unit) =
    Page("Your money", o.today.withYear()) {
        if (!o.settings.isSetUp) Block {
            Heading("Start with your balance")
            Quiet("Enter what is in your account now. MonFinancer keeps it up to date from there.")
            Button(onSetUp) { Text("Set up") }
        } else SafeCard(o)

        Block {
            Heading("Spending in ${o.today.month.name.lowercase().replaceFirstChar(Char::uppercase)}")
            if (o.monthBudget > 0) {
                Bar(o.monthSpent.toFloat() / o.monthBudget, if (o.monthExpected > o.monthBudget) extra.warning else MaterialTheme.colorScheme.primary, 10.dp)
            }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Figure("So far", o.monthSpent)
                Figure("Expected by month end", o.monthExpected)
                if (o.monthBudget > 0) Figure("Budgeted", o.monthBudget)
            }
        }

        o.unusual.take(2).forEach { u ->
            Surface(color = extra.warningSoft, shape = MaterialTheme.shapes.large) {
                Row(Modifier.fillMaxWidth().padding(14.dp), Arrangement.spacedBy(12.dp)) {
                    Icon(R("warning"), null, tint = extra.warning)
                    Column {
                        Text("${u.category.label} is ${"%.1f".format(java.util.Locale.ENGLISH, u.times)}× your usual week", fontWeight = FontWeight.SemiBold)
                        Quiet("${Rupiah.format(u.thisWeek)} in the last 7 days. A usual week is ${Rupiah.format(u.usualWeek)}.", color = extra.onWarningSoft)
                    }
                }
            }
        }

        if (o.toReview.isNotEmpty() || o.waiting.isNotEmpty()) Block(onClick = { go(Tab.SYNC) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val n = o.toReview.size + o.waiting.size
                    Text(if (n == 1) "1 receipt to check" else "$n receipts to check", fontWeight = FontWeight.SemiBold)
                    Quiet(if (o.toReview.isEmpty()) "No matching bank payment yet" else "${o.toReview.size} with a possible bank payment")
                }
                Icon(R("next"), null)
            }
        }

        if (o.budgets.isNotEmpty()) Block {
            Heading("Budgets")
            o.budgets.forEach { BudgetLine(it) }
        }

        Block {
            Heading("Recent") { if (o.entries.isNotEmpty()) TextButton(onAll) { Text("See all") } }
            if (o.entries.isEmpty()) Quiet("Nothing yet. Scan a receipt, turn on bank alerts in Settings, or add a transaction.")
            Column { o.entries.take(5).forEach { EntryLine(it) { onEntry(it) } } }
            OutlinedButton(onAdd, Modifier.fillMaxWidth()) { Text("Add transaction") }
        }
    }

@Composable
private fun SafeCard(o: Overview) = Block(Color(0xFF1E6B52)) {
    val s = o.safe
    val soft = Color(0xFFD4ECE2)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text("Safe to spend until payday", color = soft, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Text(if (s.daysLeft == 1) "1 day" else "${s.daysLeft} days", color = soft, fontSize = 14.sp)
    }
    Money(s.amount, 36, Color.White)
    Text(
        if (s.left < 0) "Short by ${Rupiah.format(-s.left)} before ${s.payday.short()}" else "About ${Rupiah.format(s.perDay)} a day until ${s.payday.short()}",
        color = Color.White, fontSize = 14.sp
    )
    HorizontalDivider(color = Color(0xFF3B8268))
    @Composable fun line(name: String, amount: Long) = Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(name, color = soft, fontSize = 13.sp)
        Text(Rupiah.format(amount), color = Color.White, fontSize = 13.sp, style = Numbers, fontWeight = FontWeight.Medium)
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        line("Balance", o.balance)
        if (s.billsDue > 0) line("Bills before payday", -s.billsDue)
        if (s.savings > 0) line("Goals this month", -s.savings)
        if (s.buffer > 0) line("Safety buffer", -s.buffer)
    }
}

@Composable
private fun Figure(label: String, amount: Long) = Column {
    Text(Rupiah.short(amount), style = Numbers, fontWeight = FontWeight.SemiBold)
    Quiet(label)
}

@Composable
fun BudgetLine(b: BudgetStatus) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val over = b.spent > b.limit
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(b.category.label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Quiet(if (over) "Over by ${Rupiah.short(b.spent - b.limit)}" else "${Rupiah.short(b.spent)} of ${Rupiah.short(b.limit)}", color = if (over) extra.warning else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Bar(b.spent.toFloat() / b.limit, if (b.spent > b.limit * 0.9) extra.warning else MaterialTheme.colorScheme.primary)
}

@Composable
fun AllEntriesScreen(o: Overview, onBack: () -> Unit, onEntry: (Entry) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    val shown = remember(o.entries, search) {
        o.entries.filter { search.isBlank() || it.merchant.contains(search.trim(), true) || it.category.label.contains(search.trim(), true) }.groupBy { it.date }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Header("Transactions", onBack = onBack)
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth().padding(vertical = 8.dp), label = { Text("Search by name or category") }, singleLine = true)
            if (shown.isEmpty()) Quiet("Nothing found.")
        }
        shown.forEach { (date, list) ->
            item(key = date.toString()) { Text(date.withYear(), Modifier.padding(top = 14.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            items(list, key = { it.id }) { EntryLine(it) { onEntry(it) } }
        }
    }
}

/** [row] null adds a new transaction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditSheet(row: TransactionRow?, vm: MoneyViewModel, today: java.time.LocalDate, onClose: () -> Unit) {
    var amount by rememberSaveable { mutableStateOf(row?.amount?.digits().orEmpty()) }
    var merchant by rememberSaveable { mutableStateOf(row?.merchant.orEmpty()) }
    var incoming by rememberSaveable { mutableStateOf(row?.direction == Direction.IN) }
    var category by rememberSaveable { mutableStateOf(row?.category ?: Category.OTHER) }
    var picked by rememberSaveable { mutableStateOf(false) }
    var date by rememberSaveable { mutableStateOf(row?.at?.toLocalDate() ?: today) }

    LaunchedEffect(merchant, incoming) {
        if (row != null || picked) return@LaunchedEffect
        category = if (incoming) Category.INCOME else vm.store.guessCategory(merchant).category.takeIf { it != Category.INCOME } ?: Category.OTHER
    }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), Arrangement.spacedBy(12.dp)) {
            Heading(if (row == null) "Add transaction" else "Edit transaction")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!incoming, { incoming = false; if (category == Category.INCOME) category = Category.OTHER }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Money out") }
                SegmentedButton(incoming, { incoming = true; if (category.countsAsSpending) category = Category.INCOME }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Money in") }
            }
            MoneyField("Amount", amount, { amount = it })
            OutlinedTextField(merchant, { merchant = it.take(60) }, Modifier.fillMaxWidth(), label = { Text(if (incoming) "From" else "Paid to") }, singleLine = true)
            Choice("Category", category, if (incoming) listOf(Category.INCOME, Category.TRANSFER, Category.SAVINGS) else Category.entries - Category.INCOME, { it.label }) { category = it; picked = true }
            DateField("Date", date) { date = it }
            Button({
                val base = row ?: TransactionRow(amount = 0, direction = Direction.OUT, merchant = "", category = Category.OTHER, at = vm.timeFor(date, null), source = Source.MANUAL)
                vm.act("Saved.") {
                    save(base.copy(amount = amount.amount(), direction = if (incoming) Direction.IN else Direction.OUT, merchant = merchant.trim(), category = category, at = vm.timeFor(date, row?.at)), learn = picked)
                }
                onClose()
            }, Modifier.fillMaxWidth().height(50.dp), enabled = amount.amount() > 0 && merchant.isNotBlank()) { Text("Save") }
            if (row != null) TextButton({ vm.act("Deleted.") { deleteTransaction(row.id) }; onClose() }, Modifier.fillMaxWidth()) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
