package com.monfinancer.ui

import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.monfinancer.core.Entry
import com.monfinancer.data.TransactionRow
import kotlinx.coroutines.launch

enum class Tab(val label: String, val icon: String) {
    HOME("Home", "home"), PLAN("Plan", "plan"), SCAN("Scan", "scan"), SYNC("Receipts", "sync"), SETTINGS("Settings", "settings")
}

@Composable
fun AppRoot() {
    val app = LocalContext.current.applicationContext as Application
    val vm = viewModel { MoneyViewModel(app) }
    val overview by vm.overview.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var showAll by rememberSaveable { mutableStateOf(false) }
    var setUp by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TransactionRow?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val saved = rememberSaveableStateHolder()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refreshDate() }
    LaunchedEffect(Unit) { vm.message.collect { snackbar.currentSnackbarData?.dismiss(); launch { snackbar.showSnackbar(it) } } }
    BackHandler(showAll || tab != Tab.HOME) { if (showAll) showAll = false else tab = Tab.HOME }

    val open: (Entry) -> Unit = { e ->
        // Unmatched receipts are handled where their match would appear.
        if (e.id.startsWith("t")) editing = overview?.transactions?.get(e.id.drop(1).toLong()) else { showAll = false; tab = Tab.SYNC }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Tab.entries.forEach { t -> NavigationBarItem(tab == t, { tab = t; showAll = false }, { Icon(R(t.icon), null) }, label = { Text(t.label, maxLines = 1) }) }
            }
        }
    ) { inner ->
        val o = overview ?: return@Scaffold
        Box(Modifier.padding(inner).consumeWindowInsets(inner)) {
            if (showAll) AllEntriesScreen(o, { showAll = false }, open) else saved.SaveableStateProvider(tab) {
                when (tab) {
                    Tab.HOME -> HomeScreen(o, { tab = it }, { setUp = true }, { showAll = true }, { adding = true }, open)
                    Tab.PLAN -> PlanScreen(o, vm) { setUp = true }
                    Tab.SCAN -> ScanScreen(vm, o.today) { tab = Tab.SYNC }
                    Tab.SYNC -> SyncScreen(o, vm, { tab = it }) { text, action, undo ->
                        scope.launch { if (snackbar.showSnackbar(text, action, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) undo() }
                    }
                    Tab.SETTINGS -> SettingsScreen(o, vm) { setUp = true }
                }
            }
        }
        if (setUp) SetUpSheet(o, vm) { setUp = false }
        if (adding) EditSheet(null, vm, o.today) { adding = false }
        editing?.let { EditSheet(it, vm, o.today) { editing = null } }
    }
}
