package com.onde.heatmap

import com.onde.data.SurveyPointWithNearby
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiConnection
import com.onde.wifi.crowding
import com.onde.wifi.withoutRadioOf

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
 * How crowded the connection's channel is, see [crowding]. Null without scan results or a known
 * BSSID, because the phone's own access point can't be told apart then.
 */
internal fun interferenceScore(connection: WifiConnection, nearby: List<AccessPoint>): Float? {
    if (connection.bssid == null || nearby.isEmpty()) return null
    val own = nearby.find { it.bssid == connection.bssid }
    return crowding(
        centerFrequencyMhz = own?.centerFrequencyMhz ?: connection.frequencyMhz,
        widthMhz = own?.channelWidthMhz ?: 20,
        others = nearby.withoutRadioOf(connection),
    )
}
