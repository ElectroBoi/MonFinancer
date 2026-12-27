package com.monfinancer.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.monfinancer.BuildConfig
import com.monfinancer.core.Rupiah
import com.monfinancer.data.BankAlertService
import com.monfinancer.data.SampleData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDateTime

@Composable
fun SettingsScreen(o: Overview, vm: MoneyViewModel, onSetUp: () -> Unit) = Page {
    val context = LocalContext.current
    val s = o.settings
    fun allowed() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
    var allowed by remember { mutableStateOf(allowed()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = allowed()
        if (allowed && s.readAlerts) BankAlertService.apply(context, true)
    }
    var pickApps by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf(false) }
    var sample by remember { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri -> uri?.let(vm::export) }

    Block {
        Toggle("Read bank alerts", "Turns payment notifications into transactions. The alert text is not kept.", s.readAlerts, vm::setReadAlerts)
        if (s.readAlerts) {
            if (!allowed) Surface(color = WarningGround, shape = MaterialTheme.shapes.medium) {
                Column(Modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    Text("Android needs your permission", fontWeight = FontWeight.SemiBold, color = Rally.Yellow)
                    Quiet("Turn on MonFinancer in the list that opens. If it is greyed out, open the app's info page, tap the three dots and choose \"Allow restricted settings\", then try again.", color = Rally.Yellow)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MainButton({ openListenerSettings(context) }) { Text("Give access") }
                        TextLink({ context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))) }) { Text("App info") }
                    }
                }
            }
            HorizontalDivider()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Apps to read", fontWeight = FontWeight.Medium)
                    Quiet(when (s.alertApps.size) { 0 -> "None chosen, so nothing is read yet"; 1 -> "1 app. All others are ignored"; else -> "${s.alertApps.size} apps. All others are ignored" })
                }
                TextLink({ pickApps = true }) { Text("Choose") }
            }
        } else Quiet("Off: Android sends no notifications to this app. Scanning and adding by hand still work.")
    }

    Block {
        Toggle("Link sure matches by itself", "When a receipt and payment agree at 90% or more. You can separate them later.", s.autoLink) { on -> vm.changeSettings { it.copy(autoLink = on) } }
    }

    Block {
        Heading("Balance and payday") { TextLink(onSetUp) { Text(if (s.isSetUp) "Edit" else "Set up") } }
        if (s.isSetUp) Quiet("Balance ${Rupiah.format(o.balance)}\nMonthly income ${Rupiah.format(s.income)}\nPayday on day ${s.payday}\nSafety buffer ${Rupiah.format(s.buffer)}")
    }

    Block(MaterialTheme.colorScheme.primaryContainer) {
        Text("Your data stays on this phone", fontWeight = FontWeight.SemiBold)
        Quiet("MonFinancer has no internet permission, so it cannot send anything out. It is also left out of Android backups: export a copy before you change phones.", color = MaterialTheme.colorScheme.onPrimaryContainer)
    }

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SideButton({
            try { export.launch("monfinancer-${o.today}.csv") } catch (e: ActivityNotFoundException) { vm.say("No app can save files on this phone.") }
        }, Modifier.weight(1f)) { Text("Export CSV") }
        SideButton({ erase = true }, Modifier.weight(1f)) { Text("Erase all data", color = MaterialTheme.colorScheme.error) }
    }
    if (BuildConfig.DEBUG) TextLink({ sample = true }, Modifier.fillMaxWidth()) { Text("Test build: load sample data") }
    Quiet("Version ${BuildConfig.VERSION_NAME} · Design based on Rally by the Android Open Source Project (Apache 2.0). Fonts: Eczar (SIL OFL 1.1) and Roboto Condensed (Apache 2.0).")

    if (pickApps) AppPicker(s.alertApps, { pickApps = false }) { chosen -> vm.changeSettings { it.copy(alertApps = chosen) } }
    if (erase) Ask("Erase all data?", "This deletes every transaction, receipt, budget, goal and setting. It cannot be undone.", "Erase", {
        BankAlertService.apply(context, false)
        vm.act("Everything was erased.") { eraseEverything() }
    }) { erase = false }
    if (sample) Ask("Load sample data?", "This first erases everything in the app.", "Erase and load", { vm.act("Sample data loaded.") { SampleData.load(this, LocalDateTime.now().withNano(0)) } }) { sample = false }
}

@Composable
private fun Toggle(title: String, text: String, on: Boolean, change: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change), Arrangement.spacedBy(12.dp), Alignment.CenterVertically
) {
    Column(Modifier.weight(1f)) { Text(title, fontWeight = FontWeight.SemiBold); Quiet(text) }
    Switch(on, null)
}

private fun openListenerSettings(context: Context) {
    val direct = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Intent(ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
        .putExtra(EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, BankAlertService.component(context).flattenToString()) else null
    listOfNotNull(direct, Intent(ACTION_NOTIFICATION_LISTENER_SETTINGS)).any { intent ->
        try { context.startActivity(intent); true } catch (e: ActivityNotFoundException) { false }
    }
}

private data class InstalledApp(val id: String, val name: String, val likelyBank: Boolean)
private val BANK_WORDS = Regex("""bank|bca|bri|bni|mandiri|livin|brimo|wondr|btn|cimb|danamon|permata|ocbc|jago|jenius|seabank|neo|blu|gopay|gojek|ovo|dana|shopeepay|linkaja|astrapay|pay\b|wallet""", RegexOption.IGNORE_CASE)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppPicker(chosen: Set<String>, onClose: () -> Unit, onChange: (Set<String>) -> Unit) {
    val context = LocalContext.current
    val apps by produceState<List<InstalledApp>?>(null) {
        value = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                .filter { it.activityInfo.packageName != context.packageName }.distinctBy { it.activityInfo.packageName }
                .map { val name = it.loadLabel(pm).toString(); InstalledApp(it.activityInfo.packageName, name, BANK_WORDS.containsMatchIn(name)) }
                .sortedWith(compareBy({ it.id !in chosen }, { !it.likelyBank }, { it.name.lowercase() }))
        }
    }
    var search by remember { mutableStateOf("") }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
            Heading("Apps to read") { TextLink(onClose) { Text("Done") } }
            Quiet("Choose only your bank and e-wallet apps. Likely ones are listed first.")
            OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), label = { Text("Search") }, singleLine = true)
            val list = apps
            if (list == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(list.filter { it.name.contains(search.trim(), true) }, key = { it.id }) { app ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(app.id in chosen, role = Role.Checkbox) { on ->
                        onChange(if (on) chosen + app.id else chosen - app.id)
                    }, verticalAlignment = Alignment.CenterVertically) {
                        Text(app.name, Modifier.weight(1f)); Checkbox(app.id in chosen, null)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetUpSheet(o: Overview, vm: MoneyViewModel, onClose: () -> Unit) {
    val s = o.settings
    var balance by remember { mutableStateOf(o.balance.digits()) }
    var income by remember { mutableStateOf(s.income.digits()) }
    var payday by remember { mutableIntStateOf(s.payday) }
    var buffer by remember { mutableStateOf(s.buffer.digits()) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(), Arrangement.spacedBy(8.dp)) {
            Heading("Balance and payday")
            MoneyField("Balance right now", balance, { balance = it }, help = "New transactions are added to or taken from this")
            MoneyField("Monthly income", income, { income = it }, help = "Used until your salary is recognised")
            Choice("Payday", payday, (1..31).toList(), { if (it == 31) "Last day of the month" else "Day $it" }) { payday = it }
            MoneyField("Safety buffer", buffer, { buffer = it }, help = "Never counted as safe to spend")
            MainButton({
                val amount = balance.amount()
                vm.changeSettings {
                    // Leaving the figure alone must not reset the starting point.
                    val same = it.isSetUp && (amount == o.balance || (o.balance < 0 && balance.isEmpty()))
                    it.copy(balance = if (same) it.balance else amount, balanceAt = if (same) it.balanceAt else LocalDateTime.now().withNano(0),
                        income = income.amount(), payday = payday, buffer = buffer.amount())
                }
                vm.refreshDate(); vm.say("Saved."); onClose()
            }, Modifier.fillMaxWidth().height(50.dp)) { Text("Save") }
        }
    }
}
