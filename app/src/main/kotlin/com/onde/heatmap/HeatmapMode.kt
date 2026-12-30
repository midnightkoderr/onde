package com.onde.heatmap

import com.onde.data.SurveyPointWithNearby
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiConnection
import com.onde.wifi.signalQuality
import kotlin.math.max
import kotlin.math.min

enum class HeatmapMode {
    /** RSSI in dBm. */
    SIGNAL,

    /** Transmit link speed in Mbps. */
    LINK_SPEED,

    /** Which access point the phone was connected to. */
    ROAMING,

    /** How crowded the connection's channel is, see [interferenceScore]. */
    INTERFERENCE,
}

/**
 * The value a pin adds to the heatmap, or null when it has none. With a [bssid], the signal comes
 * from that access point even when the phone was connected to another one. The other modes describe
 * the connection itself, so they only use pins that were connected to it.
 */
internal fun SurveyPointWithNearby.valueFor(mode: HeatmapMode, bssid: String?): Float? {
    val connection = point.connection
    val isWanted = bssid == null || connection.bssid == bssid
    return when (mode) {
        HeatmapMode.SIGNAL ->
            if (isWanted) {
                connection.rssiDbm.toFloat()
            } else {
                nearby.find { it.accessPoint.bssid == bssid }?.accessPoint?.rssiDbm?.toFloat()
            }
        HeatmapMode.LINK_SPEED -> connection.txMbps?.toFloat()?.takeIf { isWanted }
        HeatmapMode.INTERFERENCE ->
            if (isWanted) interferenceScore(connection, nearby.map { it.accessPoint }) else null
        HeatmapMode.ROAMING -> error("Roaming zones have no scalar value")
    }
}

/**
 * From 0 (channel to itself) to 100 (crowded). Each foreign access point takes a share of the channel
 * that grows with its signal and with how much of the channel it overlaps. Null without scan results
 * or a known BSSID, because the phone's own access point can't be told apart then.
 */
internal fun interferenceScore(connection: WifiConnection, nearby: List<AccessPoint>): Float? {
    val bssid = connection.bssid ?: return null
    if (nearby.isEmpty()) return null
    val own = nearby.find { it.bssid == bssid }
    val width = own?.channelWidthMhz ?: 20
    val center = own?.centerFrequencyMhz ?: connection.frequencyMhz

    var free = 1f
    for (other in nearby) {
        if (isSameRadio(connection, bssid, other)) continue
        val overlap = overlapMhz(center, width, other.centerFrequencyMhz, other.channelWidthMhz)
        free *= 1 - overlap / width * signalQuality(other.rssiDbm) / 100f
    }
    return 100 * (1 - free)
}

private fun overlapMhz(centerA: Int, widthA: Int, centerB: Int, widthB: Int): Float {
    val low = max(centerA - widthA / 2f, centerB - widthB / 2f)
    val high = min(centerA + widthA / 2f, centerB + widthB / 2f)
    return max(high - low, 0f)
}

/**
 * Routers send several networks, such as a guest one, from one radio. Their BSSIDs usually differ
 * only in the first or last byte, and they don't compete with each other.
 */
private fun isSameRadio(connection: WifiConnection, bssid: String, other: AccessPoint): Boolean =
    other.bssid == bssid ||
        (other.frequencyMhz == connection.frequencyMhz && other.bssid.middleBytes() == bssid.middleBytes())

private fun String.middleBytes() = substringAfter(':').substringBeforeLast(':')
