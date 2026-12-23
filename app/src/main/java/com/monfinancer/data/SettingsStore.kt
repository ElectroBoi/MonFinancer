package com.monfinancer.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime

data class Settings(
    /** Account balance as the user last typed it, true at [balanceAt]. */
    val balance: Long = 0,
    val balanceAt: LocalDateTime? = null,
    val income: Long = 0,
    val payday: Int = 25,
    val buffer: Long = 0,
    val readAlerts: Boolean = false,
    val alertApps: Set<String> = emptySet(),
    val autoLink: Boolean = true
) {
    val isSetUp: Boolean get() = balanceAt != null
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val flow: StateFlow<Settings> = state
    val now: Settings get() = state.value

    @Synchronized
    fun update(change: (Settings) -> Settings) {
        val s = change(state.value)
        prefs.edit()
            .putLong("balance", s.balance).putString("balanceAt", s.balanceAt?.toString())
            .putLong("income", s.income).putInt("payday", s.payday).putLong("buffer", s.buffer)
            .putBoolean("readAlerts", s.readAlerts).putStringSet("alertApps", s.alertApps)
            .putBoolean("autoLink", s.autoLink).apply()
        state.value = s
    }

    private fun load() = Settings(
        balance = prefs.getLong("balance", 0),
        balanceAt = prefs.getString("balanceAt", null)?.let(LocalDateTime::parse),
        income = prefs.getLong("income", 0),
        payday = prefs.getInt("payday", 25),
        buffer = prefs.getLong("buffer", 0),
        readAlerts = prefs.getBoolean("readAlerts", false),
        alertApps = prefs.getStringSet("alertApps", emptySet()).orEmpty().toSet(),
        autoLink = prefs.getBoolean("autoLink", true)
    )
}
