package com.monfinancer

import android.app.Application
import com.monfinancer.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MonFinancerApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val store by lazy { MoneyStore(MoneyDatabase.open(this), SettingsStore(this)) }
    val receiptReader: ReceiptReader by lazy { MlKitReceiptReader(this) }
}
