package com.monfinancer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monfinancer.core.*
import com.monfinancer.data.TransactionRow

@Composable
fun HomeScreen(o: Overview, go: (Tab) -> Unit, onSetUp: () -> Unit, onAll: () -> Unit, onAdd: () -> Unit, onEntry: (Entry) -> Unit) = Page {
    if (o.settings.isSetUp) SafeToSpendRing(o) else Ring(emptyList()) {
        Text("Start with your balance", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Quiet("Enter what is in your account now", Modifier.padding(vertical = 10.dp), centered = true)
        MainButton(onSetUp) { Text("Set up") }
    }

    val receipts = o.toReview.size + o.waiting.size
    if (o.unusual.isNotEmpty() || receipts > 0) Surface(Modifier.fillMaxWidth(), color = Rally.Card) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text("Alerts", Modifier.padding(vertical = 14.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)
            o.unusual.take(2).forEach { u ->
                HorizontalDivider(color = Rally.Ground)
                Alert(
                    "${u.category.label} is ${"%.1f".format(java.util.Locale.ENGLISH, u.times)}× your usual week",
                    "${Rupiah.format(u.thisWeek)} in the last 7 days, usually ${Rupiah.format(u.usualWeek)}", "warning"
                )
            }
            if (receipts > 0) {
                HorizontalDivider(color = Rally.Ground)
                Alert(
                    if (receipts == 1) "1 receipt to check" else "$receipts receipts to check",
                    if (o.toReview.isEmpty()) "No matching bank payment yet" else "${o.toReview.size} with a possible bank payment", "next", Modifier.clickable { go(Tab.SYNC) }
                )
            }
        }
    }

    val month = o.today.month.name.lowercase().replaceFirstChar(Char::uppercase)
    FigureCard(
        "Spent in $month", o.monthSpent, o.spentBy.map { Slice(it.value, it.key.color) },
        onSeeAll = if (o.budgets.isEmpty()) null else ({ go(Tab.PLAN) }), more = "SEE BUDGETS"
    ) {
        Quiet("Expected by month end: ${Rupiah.short(o.monthExpected)}" + if (o.monthBudget > 0) " · Budgeted: ${Rupiah.short(o.monthBudget)}" else "", Modifier.padding(vertical = 10.dp))
        o.budgets.sortedByDescending { it.spent.toDouble() / it.limit }.take(3).forEachIndexed { i, b -> BudgetLine(b, last = i == 2 || i == o.budgets.lastIndex) }
    }

    val bills = o.recurring.filter { it.direction == Direction.OUT }.sortedBy { it.nextDue }
    if (bills.isNotEmpty()) FigureCard(
        "Coming up", bills.sumOf { it.amount }, bills.mapIndexed { i, b -> Slice(b.amount, Rally.Bills[i % 4]) }, onSeeAll = { go(Tab.PLAN) }
    ) {
        bills.take(3).forEachIndexed { i, b ->
            BarRow(Rally.Bills[i % 4], b.name, "Due ${b.nextDue.short()}", "−" + Rupiah.format(b.amount).removePrefix("Rp "), last = i == minOf(2, bills.lastIndex))
        }
    }

    FigureCard("Recent", null, o.entries.take(4).map { Slice(it.amount, it.category.color) }, onSeeAll = if (o.entries.isEmpty()) null else onAll) {
        if (o.entries.isEmpty()) Quiet("Nothing yet. Scan a receipt, turn on bank alerts in Settings, or add a transaction.", Modifier.padding(vertical = 12.dp))
        o.entries.take(4).forEachIndexed { i, e -> EntryLine(e, last = i == 3 || i == o.entries.lastIndex) { onEntry(e) } }
    }
    SideButton(onAdd, Modifier.fillMaxWidth()) { Text("Add transaction") }
}

@Composable
private fun Alert(title: String, detail: String, icon: String, modifier: Modifier = Modifier) =
    Row(modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title); Quiet(detail) }
        Icon(R(icon), null, tint = if (icon == "warning") Rally.Amber else Color.White)
    }

/** The whole ring is the balance; the bright green arc is the part still free. */
@Composable
private fun SafeToSpendRing(o: Overview) {
    val s = o.safe
    Ring(listOf(Slice(s.amount, Rally.Green), Slice(s.billsDue, Rally.Coral), Slice(s.savings, Rally.Sky), Slice(s.buffer, Rally.Yellow))) {
        Text("Safe to spend", style = MaterialTheme.typography.titleSmall)
        BigMoney(s.amount)
        if (s.left < 0) Text("Short by ${Rupiah.format(-s.left)}", color = Rally.Amber)
        else Quiet("About ${Rupiah.format(s.perDay)} a day", centered = true)
        Quiet("${if (s.daysLeft == 1) "1 day" else "${s.daysLeft} days"} until payday, ${s.payday.short()}", centered = true)
    }
    val held = buildList {
        if (s.billsDue > 0) add(Triple(Rally.Coral, "Bills", "Due before payday") to s.billsDue)
        if (s.savings > 0) add(Triple(Rally.Sky, "Goals", "Still to put aside this month") to s.savings)
        if (s.buffer > 0) add(Triple(Rally.Yellow, "Safety buffer", "Never counted as free") to s.buffer)
    }
    FigureCard("Balance", o.balance, listOf(Slice(s.amount, Rally.Green)) + held.map { Slice(it.second, it.first.first) }) {
        held.forEachIndexed { i, (what, amount) -> BarRow(what.first, what.second, what.third, "−" + Rupiah.format(amount).removePrefix("Rp "), last = i == held.lastIndex) }
    }
}

@Composable
fun BudgetLine(b: BudgetStatus, last: Boolean = false) {
    val over = b.spent > b.limit
    BarRow(
        b.category.color, b.category.label, "${Rupiah.short(b.spent)} of ${Rupiah.short(b.limit)}", Rupiah.short(kotlin.math.abs(b.limit - b.spent)),
        last = last, amountColor = if (over) Rally.Amber else Color.White, under = if (over) "Over" else "Left"
    )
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
            items(list, key = { it.id }) { e -> EntryLine(e, showDate = false) { onEntry(e) } }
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
            MainButton({
                val base = row ?: TransactionRow(amount = 0, direction = Direction.OUT, merchant = "", category = Category.OTHER, at = vm.timeFor(date, null), source = Source.MANUAL)
                vm.act("Saved.") {
                    save(base.copy(amount = amount.amount(), direction = if (incoming) Direction.IN else Direction.OUT, merchant = merchant.trim(), category = category, at = vm.timeFor(date, row?.at)), learn = picked)
                }
                onClose()
            }, Modifier.fillMaxWidth().height(50.dp), enabled = amount.amount() > 0 && merchant.isNotBlank()) { Text("Save") }
            if (row != null) TextLink({ vm.act("Deleted.") { deleteTransaction(row.id) }; onClose() }, Modifier.fillMaxWidth()) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
