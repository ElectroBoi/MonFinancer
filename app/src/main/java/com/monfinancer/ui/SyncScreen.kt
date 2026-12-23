package com.monfinancer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.monfinancer.core.*
import com.monfinancer.data.ReceiptRow
import java.util.Locale

@Composable
fun SyncScreen(o: Overview, vm: MoneyViewModel, go: (Tab) -> Unit, showDone: (String, String, () -> Unit) -> Unit) = Page("Receipts and bank", "Each receipt is paired with one bank payment") {
    var deleting by remember { mutableStateOf<ReceiptRow?>(null) }

    if (!o.settings.readAlerts) Block {
        Text("Bank alerts are off", fontWeight = FontWeight.SemiBold)
        Quiet("Receipts are compared only with transactions you add by hand.")
        OutlinedButton({ go(Tab.SETTINGS) }) { Text("Open settings") }
    }

    if (o.toReview.isEmpty() && o.waiting.isEmpty()) Block {
        Text(if (o.linked.isEmpty()) "No receipts yet" else "All receipts are matched", fontWeight = FontWeight.SemiBold)
        if (o.linked.isEmpty()) Quiet("Scan one and it will be compared with your bank payments.")
        Button({ go(Tab.SCAN) }) { Text("Scan receipt") }
    }

    o.toReview.forEach { pair ->
        Block {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Tag(if (pair.score.total >= 0.85) "Likely match" else "Possible match", pair.score.total >= 0.85)
                Text("%.0f%%".format(Locale.ENGLISH, pair.score.total * 100), fontSize = 22.sp, fontWeight = FontWeight.Bold, style = Numbers)
            }
            Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(8.dp)) {
                val r = pair.receipt
                val p = pair.payment
                Side("Receipt", r.merchant, r.total, r.date.short() + (r.time?.let { " · ${it.clock()}" } ?: ""), r.cardLast4, Modifier.weight(1f))
                Side(if (p.source == Source.NOTIFICATION) "Bank" else "Added by hand", p.merchant.ifBlank { "No name given" }, p.amount, "${p.at.toLocalDate().short()} · ${p.at.toLocalTime().clock()}", p.cardLast4, Modifier.weight(1f))
            }
            if (pair.score.difference > 0) Quiet("The bank charged ${Rupiah.format(pair.score.difference)} more. This may be a card or service fee.", color = extra.warning)
            Signal("Amount", pair.score.amount); Signal("Time", pair.score.time); Signal("Name", pair.score.merchant); Signal("Card", pair.score.card)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({
                    vm.act { reject(pair.receipt.id, pair.payment.id) }
                    showDone("Kept apart.", "Undo") { vm.act { undoReject(pair.receipt.id, pair.payment.id) } }
                }, Modifier.weight(1f)) { Text("Not a match") }
                Button({ vm.act("Linked.") { link(pair.receipt.id, pair.payment.id) } }, Modifier.weight(1f)) { Text("Link them") }
            }
        }
    }

    if (o.waiting.isNotEmpty()) Block {
        Heading("Waiting for a bank payment")
        o.waiting.forEach { r ->
            Column {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    Column { Text(r.merchant, fontWeight = FontWeight.Medium); Quiet("${r.date.short()} · ${r.category.label}") }
                    Money(r.total)
                }
                Row {
                    TextButton({ vm.act("Marked as cash.") { setCash(r.id, true) } }, contentPadding = PaddingValues(end = 12.dp)) { Text("I paid cash") }
                    TextButton({ deleting = r }) { Text("Delete") }
                }
            }
        }
    }

    if (o.linked.isNotEmpty()) Block {
        Heading("Linked") { Quiet("${o.linked.size}") }
        o.linked.take(20).forEach { l ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(l.payment.merchant, fontWeight = FontWeight.Medium); Quiet("${l.receipt.date.short()} · ${Rupiah.format(l.payment.amount)}") }
                TextButton({ vm.act("Separated.") { unlink(l.receipt.id) } }) { Text("Separate") }
            }
        }
    }
    if (o.paymentsWithoutReceipt > 0) Quiet("${o.paymentsWithoutReceipt} bank payments this month have no receipt. They are still counted.")

    deleting?.let { r -> Ask("Delete this receipt?", "${r.merchant}, ${Rupiah.format(r.total)}. It will no longer count as spending.", "Delete", { vm.act("Deleted.") { deleteReceipt(r.id) } }) { deleting = null } }
}

@Composable
private fun Side(from: String, name: String, amount: Long, at: String, card: String?, modifier: Modifier) =
    Surface(modifier.fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(2.dp)) {
            Quiet(from); Text(name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp); Money(amount); Quiet(at); card?.let { Quiet("Card ending $it") }
        }
    }

@Composable
private fun Signal(name: String, value: Double?) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    Quiet(name, Modifier.width(62.dp))
    if (value == null) Quiet("Not stated on both") else {
        Box(Modifier.weight(1f)) { Bar(value.toFloat()) }
        Quiet("%.0f%%".format(Locale.ENGLISH, value * 100), Modifier.width(40.dp))
    }
}
