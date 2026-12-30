package com.onde.heatmap

import com.onde.data.NearbyAccessPoint
import com.onde.data.SurveyPoint
import com.onde.data.SurveyPointWithNearby
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiConnection
import com.onde.wifi.WifiStandard

internal const val AP_A = "02:aa:aa:aa:aa:01"
internal const val AP_B = "02:bb:bb:bb:bb:01"

internal fun connection(bssid: String? = AP_A, rssi: Int = -50, frequency: Int = 2412, tx: Int? = 300) =
    WifiConnection(
        ssid = "Home",
        bssid = bssid,
        rssiDbm = rssi,
        frequencyMhz = frequency,
        channelWidthMhz = null,
        standard = WifiStandard.WIFI_6,
        txMbps = tx,
        rxMbps = null,
    )

internal fun accessPoint(
    bssid: String,
    rssi: Int = -50,
    frequency: Int = 2412,
    center: Int = frequency,
    width: Int = 20,
) = AccessPoint(
    ssid = "Home",
    bssid = bssid,
    rssiDbm = rssi,
    frequencyMhz = frequency,
    centerFrequencyMhz = center,
    channelWidthMhz = width,
    standard = WifiStandard.WIFI_6,
)

internal fun surveyPin(x: Float, y: Float, connection: WifiConnection, vararg nearby: AccessPoint) =
    SurveyPointWithNearby(
        point = SurveyPoint(projectId = 1, x = x, y = y, recordedAt = 0, connection = connection),
        nearby = nearby.map { NearbyAccessPoint(pointId = 0, accessPoint = it) },
    )
