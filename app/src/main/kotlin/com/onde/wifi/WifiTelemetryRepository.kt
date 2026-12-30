package com.onde.wifi

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val POLL_INTERVAL_MS = 1_000L
private const val SCAN_INTERVAL_MS = 5_000L

// Just over 30 s, to stay within Android's 4 scans per 2 minutes
private const val THROTTLED_SCAN_INTERVAL_MS = 31_000L

// Keeps the readings going while the activity is recreated
private const val STOP_DELAY_MS = 5_000L

/** Live Wi-Fi readings. Polls and scans only while [telemetry] is being collected. */
@SuppressLint("MissingPermission") // Scans start only after WifiAccess.canScan
class WifiTelemetryRepository(context: Context, scope: CoroutineScope) {
    private val context = context.applicationContext
    private val wifiManager = this.context.getSystemService(WifiManager::class.java)
    private val connectivityManager = this.context.getSystemService(ConnectivityManager::class.java)
    private val locationManager = this.context.getSystemService(LocationManager::class.java)

    private val accessRefreshes = MutableStateFlow(0)

    /** Kept across collections, so that reopening the app doesn't use up the scan limit. */
    @Volatile
    private var lastScanRequestAt = -THROTTLED_SCAN_INTERVAL_MS

    // A callback registered without location access keeps hiding the SSID and BSSID after access is
    // granted, so every access change starts the readings over.
    @OptIn(ExperimentalCoroutinesApi::class)
    val telemetry: StateFlow<WifiTelemetry> =
        combine(
            accessRefreshes,
            broadcasts(LocationManager.MODE_CHANGED_ACTION).onStart { emit(Unit) },
        ) { _, _ -> readAccess() }
            .distinctUntilChanged()
            .flatMapLatest { access ->
                combine(
                    connections(),
                    if (access.canScan) scans() else flowOf(WifiScan()),
                ) { connection, scan -> WifiTelemetry(access, connection?.withWidthFrom(scan), scan) }
            }
            .flowOn(Dispatchers.Default)
            .stateIn(
                scope,
                SharingStarted.WhileSubscribed(STOP_DELAY_MS, replayExpirationMillis = 0),
                WifiTelemetry(readAccess(), connection = null, scan = WifiScan()),
            )

    /** Call after a permission request, and when the app comes back to the foreground. */
    fun refreshAccess() = accessRefreshes.update { it + 1 }

    private fun readAccess() = WifiAccess(
        hasFineLocation = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED,
        isLocationOn = LocationManagerCompat.isLocationEnabled(locationManager),
    )

    private fun connections(): Flow<WifiConnection?> {
        val polled = polledConnections()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return polled
        return combine(callbackConnections(), polled) { fromCallback, latest ->
            if (fromCallback == null) null else mergeConnection(latest, fromCallback.toConnection())
        }
    }

    // Deprecated, but the network callback reports RSSI changes too rarely for a survey
    @Suppress("DEPRECATION")
    private fun polledConnections(): Flow<WifiConnection?> = flow {
        while (true) {
            emit(wifiManager.connectionInfo?.toConnection())
            delay(POLL_INTERVAL_MS)
        }
    }

    /** Info of the connected Wi-Fi network, or null while there is none. */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun callbackConnections(): Flow<WifiInfo?> = callbackFlow {
        val callback = object : ConnectivityManager.NetworkCallback(FLAG_INCLUDE_LOCATION_INFO) {
            // Two networks overlap for a moment when the phone switches between them
            private val networks = LinkedHashMap<Network, WifiInfo>()

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                networks[network] = capabilities.transportInfo as? WifiInfo ?: return
                trySend(networks.values.last())
            }

            override fun onLost(network: Network) {
                networks.remove(network)
                trySend(networks.values.lastOrNull())
            }
        }
        trySend(null)
        val request = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
        connectivityManager.registerNetworkCallback(request, callback)
        awaitClose { connectivityManager.unregisterNetworkCallback(callback) }
    }

    private fun scans(): Flow<WifiScan> = channelFlow {
        val wasRefused = MutableStateFlow(false)
        launch {
            while (true) {
                val interval = if (isScanThrottled()) THROTTLED_SCAN_INTERVAL_MS else SCAN_INTERVAL_MS
                delay(lastScanRequestAt + interval - SystemClock.elapsedRealtime())
                lastScanRequestAt = SystemClock.elapsedRealtime()
                @Suppress("DEPRECATION") // There is no replacement
                wasRefused.value = !wifiManager.startScan()
            }
        }
        combine(
            broadcasts(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION).onStart { emit(Unit) },
            wasRefused,
        ) { _, refused ->
            WifiScan(
                accessPoints = wifiManager.scanResults.map { it.toAccessPoint() }.sortedByDescending { it.rssiDbm },
                isThrottled = isScanThrottled(),
                wasLastRequestRefused = refused,
            )
        }.collect { send(it) }
    }

    /** Android 9 always throttles. Android 10 has a switch for it, but apps can't read it. */
    private fun isScanThrottled(): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> wifiManager.isScanThrottleEnabled
        else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
    }

    private fun broadcasts(action: String): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                trySend(Unit)
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        awaitClose { context.unregisterReceiver(receiver) }
    }
}

/** WifiInfo has no channel width, so it comes from the scan result of the same access point. */
private fun WifiConnection.withWidthFrom(scan: WifiScan): WifiConnection =
    copy(channelWidthMhz = scan.accessPoints.find { it.bssid == bssid }?.channelWidthMhz)
