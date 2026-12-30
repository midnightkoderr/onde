package com.onde.wifi

import android.net.wifi.ScanResult
import android.net.wifi.SupplicantState
import android.net.wifi.WifiInfo
import android.os.Build

// What Android reports in place of values the app may not see
private const val HIDDEN_SSID = "<unknown ssid>"
private const val HIDDEN_BSSID = "02:00:00:00:00:00"
private const val INVALID_RSSI = -127

/** Null when the info doesn't describe an established connection. */
internal fun WifiInfo.toConnection(): WifiConnection? {
    if (supplicantState != SupplicantState.COMPLETED || rssi <= INVALID_RSSI) return null
    val hasDirectionalSpeeds = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    return WifiConnection(
        ssid = cleanSsid(ssid),
        bssid = bssid?.takeUnless { it == HIDDEN_BSSID },
        rssiDbm = rssi,
        frequencyMhz = frequency,
        channelWidthMhz = null,
        standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) standardOf(wifiStandard) else WifiStandard.UNKNOWN,
        txMbps = (if (hasDirectionalSpeeds) txLinkSpeedMbps else linkSpeed).takeIf { it > 0 },
        rxMbps = if (hasDirectionalSpeeds) rxLinkSpeedMbps.takeIf { it > 0 } else null,
    )
}

@Suppress("DEPRECATION") // ScanResult.SSID: the replacement needs API 33
internal fun ScanResult.toAccessPoint() = AccessPoint(
    ssid = SSID?.takeIf { it.isNotEmpty() },
    bssid = BSSID,
    rssiDbm = level,
    frequencyMhz = frequency,
    centerFrequencyMhz = centerFreq0.takeIf { it > 0 } ?: frequency,
    channelWidthMhz = when (channelWidth) {
        ScanResult.CHANNEL_WIDTH_40MHZ -> 40
        ScanResult.CHANNEL_WIDTH_80MHZ -> 80
        ScanResult.CHANNEL_WIDTH_160MHZ, ScanResult.CHANNEL_WIDTH_80MHZ_PLUS_MHZ -> 160
        ScanResult.CHANNEL_WIDTH_320MHZ -> 320
        else -> 20
    },
    standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) standardOf(wifiStandard) else WifiStandard.UNKNOWN,
)

/** Drops the quotes Android puts around text SSIDs. */
internal fun cleanSsid(raw: String?): String? = raw
    ?.takeUnless { it == HIDDEN_SSID }
    ?.let { if (it.length >= 2 && it.startsWith('"') && it.endsWith('"')) it.substring(1, it.length - 1) else it }
    ?.takeIf { it.isNotEmpty() }

private fun standardOf(value: Int): WifiStandard = when (value) {
    ScanResult.WIFI_STANDARD_LEGACY -> WifiStandard.LEGACY
    ScanResult.WIFI_STANDARD_11N -> WifiStandard.WIFI_4
    ScanResult.WIFI_STANDARD_11AC -> WifiStandard.WIFI_5
    ScanResult.WIFI_STANDARD_11AX -> WifiStandard.WIFI_6
    ScanResult.WIFI_STANDARD_11BE -> WifiStandard.WIFI_7
    ScanResult.WIFI_STANDARD_11AD -> WifiStandard.WIGIG
    else -> WifiStandard.UNKNOWN
}

/**
 * Combines the polled reading with the one from the network callback. The polled one is fresher, so
 * it wins as a whole unless Android hid its network identity.
 */
internal fun mergeConnection(polled: WifiConnection?, fromCallback: WifiConnection?): WifiConnection? = when {
    polled == null -> fromCallback
    polled.bssid != null || fromCallback == null -> polled
    else -> polled.copy(ssid = fromCallback.ssid, bssid = fromCallback.bssid)
}
