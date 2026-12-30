package com.onde.wifi

enum class WifiStandard {
    UNKNOWN,
    LEGACY,
    WIFI_4,
    WIFI_5,
    WIFI_6,
    WIFI_7,
    WIGIG,
    ;

    /** Wi-Fi 6E is the same standard as Wi-Fi 6, used in the 6 GHz band. */
    fun label(frequencyMhz: Int): String? = when (this) {
        UNKNOWN -> null
        LEGACY -> "802.11a/b/g"
        WIFI_4 -> "Wi-Fi 4"
        WIFI_5 -> "Wi-Fi 5"
        WIFI_6 -> if (WifiBand.of(frequencyMhz) == WifiBand.GHZ_6) "Wi-Fi 6E" else "Wi-Fi 6"
        WIFI_7 -> "Wi-Fi 7"
        WIGIG -> "WiGig"
    }
}

/** The active connection at one moment. SSID and BSSID are null when Android hides them. */
data class WifiConnection(
    val ssid: String?,
    val bssid: String?,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    /** Only known once the access point also shows up in a scan. */
    val channelWidthMhz: Int?,
    val standard: WifiStandard,
    val txMbps: Int?,
    val rxMbps: Int?,
)

data class AccessPoint(
    /** Null for hidden networks. */
    val ssid: String?,
    val bssid: String,
    val rssiDbm: Int,
    val frequencyMhz: Int,
    /** Middle of the whole channel. Differs from [frequencyMhz] on channels wider than 20 MHz. */
    val centerFrequencyMhz: Int,
    val channelWidthMhz: Int,
    val standard: WifiStandard,
)

data class WifiAccess(
    val hasFineLocation: Boolean = false,
    val isLocationOn: Boolean = false,
) {
    val canScan: Boolean get() = hasFineLocation && isLocationOn
}

data class WifiScan(
    /** Strongest first. */
    val accessPoints: List<AccessPoint> = emptyList(),
    /** Android limits this app to 4 scans per 2 minutes. */
    val isThrottled: Boolean = false,
    val wasLastRequestRefused: Boolean = false,
)

data class WifiTelemetry(
    val access: WifiAccess,
    val connection: WifiConnection?,
    val scan: WifiScan,
)
