package com.monfinancer.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monfinancer.core.*
import com.monfinancer.data.GoalRow

@Composable
fun PlanScreen(o: Overview, vm: MoneyViewModel, onSetUp: () -> Unit) = Page {
    var days by rememberSaveable { mutableIntStateOf(90) }
    var editBudgets by rememberSaveable { mutableStateOf(false) }
    var goal by remember { mutableStateOf<GoalRow?>(null) }
    var adding by remember { mutableStateOf<GoalRow?>(null) }

    Block {
        Heading("Balance forecast")
        if (!o.settings.isSetUp) {
            Quiet("Enter your current balance to see where it is heading.")
            MainButton(onSetUp) { Text("Set up") }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(30, 90, 180).forEach { n -> FilterChip(days == n, { days = n }, { Text("$n days") }) }
            }
            BalanceChart(o.forecast.take(days + 1))
            val lowest = o.forecast.take(days + 1).minBy { it.expected }
            val negative = lowest.expected < 0
            Surface(color = if (negative) WarningGround else MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium) {
                Text(
                    if (negative) "Your balance may run out: ${about(lowest.expected)} around ${lowest.date.short()}."
                    else "Lowest point: ${about(lowest.expected)} around ${lowest.date.short()}.",
                    Modifier.fillMaxWidth().padding(12.dp, 10.dp), fontSize = 14.sp, color = if (negative) Rally.Yellow else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
            Quiet("The shaded area is the likely range. Everyday spending is estimated with: ${o.forecastMethod}.")
        }
    }

    if (o.budgets.isNotEmpty()) {
        val spent = o.budgets.sumOf { it.spent }
        Ring(o.budgets.map { Slice(it.spent, it.category.color) } + Slice(o.budgets.sumOf { (it.limit - it.spent).coerceAtLeast(0) }, Rally.Raised)) {
            Text(if (spent > o.monthBudget) "Over budget by" else "Left in budgets", style = MaterialTheme.typography.titleSmall)
            BigMoney(kotlin.math.abs(o.monthBudget - spent))
            Quiet("${Rupiah.format(spent)} spent of ${Rupiah.format(o.monthBudget)}", centered = true)
        }
    }
    Block {
        Heading("Monthly budgets") { TextLink({ editBudgets = true }) { Text(if (o.budgets.isEmpty()) "Set" else "Edit") } }
        if (o.budgets.isEmpty()) {
            Quiet(if (o.suggestedBudgets.isEmpty()) "Set a limit for the categories you want to watch." else "Start from suggestions based on your usual months and income.")
        }
        Column { o.budgets.forEachIndexed { i, b -> BudgetLine(b, i == o.budgets.lastIndex) } }
    }

    Block {
        Heading("Repeating payments")
        if (o.recurring.isEmpty()) Quiet("Bills, subscriptions and salary appear here after they repeat three times.")
        Column {
            o.recurring.forEachIndexed { i, r ->
                val incoming = r.direction == Direction.IN
                BarRow(
                    if (incoming) Rally.Mint else Rally.Bills[i % 4], r.name, (if (r.isMonthly) "Monthly" else "Every ${r.everyDays} days") + " · seen ${r.times} times",
                    (if (incoming) "+" else "−") + Rupiah.format(r.amount).removePrefix("Rp "), last = i == o.recurring.lastIndex,
                    amountColor = if (incoming) Rally.Mint else Color.White, under = "Next ${r.nextDue.short()}"
                )
            }
        }
    }

    Block {
        Heading("Goals") { TextLink({ goal = GoalRow(name = "", target = 0, saved = 0, monthly = 0) }) { Text("New goal") } }
        if (o.goals.isEmpty()) Quiet("Saving for something? Add a goal to see when you will reach it.")
        o.goals.forEach { GoalCard(it, o, onEdit = { goal = it.row }, onAdd = { adding = it.row }) }
    }

    if (editBudgets) BudgetSheet(o, vm) { editBudgets = false }
    goal?.let { GoalSheet(it, vm) { goal = null } }
    adding?.let { AddToGoal(it, o, vm) { adding = null } }
}

/** Forecasts are not exact to the rupiah, so do not print them as if they were. */
private fun about(amount: Long) = Rupiah.format(Math.round(amount / 10_000.0) * 10_000)

@Composable
private fun GoalCard(g: GoalStatus, o: Overview, onEdit: () -> Unit, onAdd: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    var monthly by remember(g.row.id, g.row.monthly) { mutableLongStateOf(g.row.monthly) }
    val plan = if (monthly == g.row.monthly) g.plan else Planner.goal(g.row.target, g.row.saved, monthly, o.today)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(g.row.name, fontWeight = FontWeight.Medium)
        Quiet("${Rupiah.short(g.row.saved)} of ${Rupiah.short(g.row.target)}")
    }
    Bar(g.row.saved.toFloat() / g.row.target, height = 10.dp)
    if (plan.monthsLeft == 0) Text("Goal reached", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold) else {
        Quiet(plan.finish?.let { "At ${Rupiah.format(monthly)} a month you finish in ${it.long()}." } ?: "Set a monthly amount to see a finish date.")
        val step = 100_000L
        Slider(
            monthly.toFloat(), { monthly = Math.round(it / step.toDouble()) * step },
            Modifier.semantics { contentDescription = "Try another monthly amount" }, valueRange = 0f..maxOf(g.row.monthly * 3, 2_000_000L).toFloat()
        )
        val extraCost = monthly - g.row.monthly
        if (extraCost > 0) {
            val spare = o.safe.left
            Quiet(if (extraCost <= spare) "Fits what is left before payday." else "More than what is left before payday (${Rupiah.format(o.safe.amount)}).", color = if (extraCost <= spare) MaterialTheme.colorScheme.primary else Rally.Amber)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (plan.monthsLeft != 0) MainButton(onAdd) { Text("Add money") }
        SideButton(onEdit) { Text("Edit goal") }
    }
}

@Composable
private fun BalanceChart(points: List<BalancePoint>) {
    var chosen by remember(points) { mutableStateOf<Int?>(null) }
    val line = MaterialTheme.colorScheme.primary
    val band = line.copy(alpha = 0.18f)
    val grid = Color.White.copy(alpha = 0.28f)
    val warn = Rally.Amber
    val top = maxOf(points.maxOf { it.high }, 1L).toFloat()
    val bottom = minOf(points.minOf { it.low }, 0L).toFloat()
    val low = points.indices.minBy { points[it].expected }
    val shown = chosen?.let { points[it] }
    Text(
        shown?.let { "${it.date.short()}: about ${about(it.expected)}" } ?: "Touch the chart to see a day", fontSize = 14.sp, style = if (shown == null) LocalTextStyle.current else Numbers,
        fontWeight = if (shown == null) FontWeight.Normal else FontWeight.SemiBold, color = if (shown == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    )
    Canvas(
        Modifier.fillMaxWidth().height(200.dp).semantics {
            contentDescription = "Balance forecast from ${about(points.first().expected)} today to ${about(points.last().expected)} on ${points.last().date.short()}"
        }.pointerInput(points) {
            fun pick(x: Float) { chosen = Math.round(x / size.width * points.lastIndex).coerceIn(0, points.lastIndex) }
            awaitEachGesture {
                val down = awaitFirstDown()
                pick(down.position.x)
                horizontalDrag(down.id) { pick(it.position.x); it.consume() }
            }
        }
    ) {
        fun x(i: Int) = size.width * i / points.lastIndex
        fun y(v: Long) = 6f + (size.height - 6f - 28.dp.toPx()) * (1 - (v - bottom) / (top - bottom))
        drawLine(grid, Offset(0f, y(0)), Offset(size.width, y(0)), 1.dp.toPx())
        // Ruler: a short mark each week, a tall one where a month begins.
        points.forEachIndexed { i, p ->
            val tall = p.date.dayOfMonth == 1
            if (tall || i % 7 == 0) drawLine(grid, Offset(x(i), size.height), Offset(x(i), size.height - (if (tall) 22 else 9).dp.toPx()), 1.dp.toPx())
        }
        drawPath(Path().apply {
            points.forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(p.high)) else lineTo(x(i), y(p.high)) }
            points.indices.reversed().forEach { lineTo(x(it), y(points[it].low)) }
            close()
        }, band)
        drawPath(Path().apply { points.forEachIndexed { i, p -> if (i == 0) moveTo(x(i), y(p.expected)) else lineTo(x(i), y(p.expected)) } }, line, style = Stroke(2.dp.toPx(), join = StrokeJoin.Round))
        drawCircle(warn, 4.5.dp.toPx(), Offset(x(low), y(points[low].expected)))
        chosen?.let {
            drawLine(line, Offset(x(it), 0f), Offset(x(it), size.height), 1.dp.toPx())
            drawCircle(line, 4.5.dp.toPx(), Offset(x(it), y(points[it].expected)))
        }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Quiet("Today"); Quiet("Flat line is Rp 0"); Quiet(points.last().date.short()) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BudgetSheet(o: Overview, vm: MoneyViewModel, onClose: () -> Unit) {
    val values = remember {
        mutableStateMapOf<Category, String>().apply { o.budgets.forEach { put(it.category, it.limit.digits()) } }
    }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).imePadding(), Arrangement.spacedBy(8.dp)) {
            Heading("Monthly budgets") {
                if (o.suggestedBudgets.isNotEmpty()) TextLink({ o.suggestedBudgets.forEach { (c, v) -> values[c] = v.digits() } }) { Text("Use suggestions") }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
                Category.spending.forEach { c -> MoneyField(c.label, values[c].orEmpty(), { values[c] = it }) }
            }
            MainButton({
                val all = Category.spending.associateWith { values[it].orEmpty().amount() }
                vm.act("Budgets saved.") { setBudgets(all) }; onClose()
            }, Modifier.fillMaxWidth().height(50.dp)) { Text("Save") }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalSheet(row: GoalRow, vm: MoneyViewModel, onClose: () -> Unit) {
    var name by remember { mutableStateOf(row.name) }
    var target by remember { mutableStateOf(row.target.digits()) }
    var saved by remember { mutableStateOf(row.saved.digits()) }
    var monthly by remember { mutableStateOf(row.monthly.digits()) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), Arrangement.spacedBy(10.dp)) {
            Heading(if (row.id == 0L) "New goal" else "Edit goal")
            OutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
            MoneyField("Target", target, { target = it })
            MoneyField("Saved so far", saved, { saved = it })
            MoneyField("Put aside each month", monthly, { monthly = it }, help = "Held back from what is safe to spend")
            MainButton({
                vm.act("Goal saved.") { dao.upsert(row.copy(name = name.trim(), target = target.amount(), saved = saved.amount(), monthly = monthly.amount())) }
                onClose()
            }, Modifier.fillMaxWidth().height(50.dp), enabled = name.isNotBlank() && target.amount() > 0) { Text("Save") }
            if (row.id != 0L) TextLink({ vm.act("Goal deleted.") { dao.deleteGoal(row.id) }; onClose() }, Modifier.fillMaxWidth()) {
                Text("Delete goal", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun AddToGoal(row: GoalRow, o: Overview, vm: MoneyViewModel, onClose: () -> Unit) {
    var amount by remember { mutableStateOf(row.monthly.digits()) }
    var record by remember { mutableStateOf(!o.settings.readAlerts) }
    AlertDialog(
        onClose, { TextLink({ vm.act("Added to ${row.name}.") { addToGoal(row.id, amount.amount(), vm.timeFor(java.time.LocalDate.now(), null), record) }; onClose() }, enabled = amount.amount() > 0) { Text("Add") } },
        dismissButton = { TextLink(onClose) { Text("Cancel") } }, title = { Text("Add to ${row.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MoneyField("Amount", amount, { amount = it })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(record, { record = it })
                    Text("Take it out of my balance. Leave this off if a bank alert reports the transfer.", fontSize = 14.sp)
                }
            }
        }
    )
}
