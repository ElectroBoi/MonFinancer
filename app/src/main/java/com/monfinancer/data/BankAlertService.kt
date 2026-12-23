package com.monfinancer.data

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.monfinancer.MonFinancerApp
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Receives notifications while switched on, and drops everything not from an app the user picked. */
class BankAlertService : NotificationListenerService() {
    private val app get() = application as MonFinancerApp

    override fun onListenerConnected() {
        running = this
        // Android reconnects by itself after a restart, so honour the switch here too.
        if (!app.store.settings.now.readAlerts) requestUnbind()
    }

    override fun onListenerDisconnected() { running = null }

    override fun onDestroy() { running = null; super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val settings = app.store.settings.now
        if (!settings.readAlerts || sbn.packageName !in settings.alertApps) return
        val n = sbn.notification
        if (n.flags and (Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT) != 0) return
        val title = n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val body = (n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: n.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val at = LocalDateTime.ofInstant(Instant.ofEpochMilli(sbn.postTime), ZoneId.systemDefault())
        app.scope.launch {
            runCatching { app.store.addAlert(sbn.packageName, title, body, at) }
                .onFailure { Log.e("BankAlertService", "Could not save an alert: ${it.javaClass.simpleName}") }
        }
    }

    companion object {
        @Volatile private var running: BankAlertService? = null

        fun component(context: Context) = ComponentName(context, BankAlertService::class.java)

        /** Off disconnects the service from Android, so no notification reaches the app at all. */
        fun apply(context: Context, on: Boolean) {
            if (on) runCatching { requestRebind(component(context)) } else runCatching { running?.requestUnbind() }
        }
    }
}
