package com.onde

import android.app.Application
import com.onde.data.OndeDatabase
import com.onde.wifi.WifiTelemetryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the objects that live as long as the app. */
class OndeApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy { OndeDatabase.create(this) }
    val wifiTelemetry by lazy { WifiTelemetryRepository(this, scope) }
}
