package com.onde.export

import com.onde.data.Project
import com.onde.data.SurveyPoint
import com.onde.data.SurveyPointWithNearby
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiBand
import com.onde.wifi.WifiStandard
import com.onde.wifi.channelOf
import com.onde.wifi.signalQuality
import java.time.Instant
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

private const val JSON_FORMAT_VERSION = 1

/** Spreadsheets run text that starts with one of these as a formula. Anyone can name a network. */
private const val FORMULA_STARTS = "=+-@\t\r"

/** One row per pin, with the connection at that place. Unknown values stay empty. */
fun surveyCsv(project: Project, points: List<SurveyPointWithNearby>): String {
    val columns = listOf<Pair<String, (SurveyPointWithNearby) -> Any?>>(
        "x" to { it.point.x.rounded() },
        "y" to { it.point.y.rounded() },
        "x_m" to { it.point.xMeters(project) },
        "y_m" to { it.point.yMeters(project) },
        "recorded_at" to { isoTime(it.point.recordedAt) },
        "ssid" to { it.point.connection.ssid },
        "bssid" to { it.point.connection.bssid },
        "rssi_dbm" to { it.point.connection.rssiDbm },
        "quality_percent" to { signalQuality(it.point.connection.rssiDbm) },
        "frequency_mhz" to { it.point.connection.frequencyMhz },
        "band" to { WifiBand.of(it.point.connection.frequencyMhz)?.label },
        "channel" to { channelOf(it.point.connection.frequencyMhz) },
        "width_mhz" to { it.point.connection.channelWidthMhz },
        "standard" to { it.point.connection.standard.label(it.point.connection.frequencyMhz) },
        "tx_mbps" to { it.point.connection.txMbps },
        "rx_mbps" to { it.point.connection.rxMbps },
        "nearby_count" to { it.nearby.size },
    )
    val rows = listOf(columns.map { it.first }) + points.map { pin -> columns.map { (_, value) -> csvCell(value(pin)) } }
    return rows.joinToString("") { it.joinToString(",", postfix = "\r\n") }
}

/** Everything in the survey, including the access points in range of each pin. Leaves out unknown values. */
fun surveyJson(project: Project, points: List<SurveyPointWithNearby>): String = JSONObject()
    .put("format", JSON_FORMAT_VERSION)
    .put(
        "project",
        JSONObject()
            .put("name", project.name)
            .put("created_at", isoTime(project.createdAt))
            .put("plan_width_px", project.planWidthPx)
            .put("plan_height_px", project.planHeightPx)
            .put("meters_per_pixel", project.metersPerPixel?.toString()?.toDouble()),
    )
    .put("pins", JSONArray(points.map { it.toJson(project) }))
    .toString(2)

private fun SurveyPointWithNearby.toJson(project: Project): JSONObject {
    val connection = point.connection
    return JSONObject()
        .put("x", point.x.rounded())
        .put("y", point.y.rounded())
        .put("x_m", point.xMeters(project))
        .put("y_m", point.yMeters(project))
        .put("recorded_at", isoTime(point.recordedAt))
        .put(
            "connection",
            JSONObject()
                .put("ssid", connection.ssid)
                .put("bssid", connection.bssid)
                .put("rssi_dbm", connection.rssiDbm)
                .putRadio(connection.frequencyMhz, connection.channelWidthMhz, connection.standard)
                .put("tx_mbps", connection.txMbps)
                .put("rx_mbps", connection.rxMbps),
        )
        .put("nearby", JSONArray(nearby.map { it.accessPoint.toJson() }))
}

private fun AccessPoint.toJson(): JSONObject = JSONObject()
    .put("ssid", ssid)
    .put("bssid", bssid)
    .put("rssi_dbm", rssiDbm)
    .putRadio(frequencyMhz, channelWidthMhz, standard)
    .put("center_frequency_mhz", centerFrequencyMhz)

private fun JSONObject.putRadio(frequencyMhz: Int, widthMhz: Int?, standard: WifiStandard): JSONObject =
    put("frequency_mhz", frequencyMhz)
        .put("band", WifiBand.of(frequencyMhz)?.label)
        .put("channel", channelOf(frequencyMhz))
        .put("width_mhz", widthMhz)
        .put("standard", standard.label(frequencyMhz))

private fun SurveyPoint.xMeters(project: Project): Double? =
    project.metersPerPixel?.let { (x * project.planWidthPx * it).rounded() }

private fun SurveyPoint.yMeters(project: Project): Double? =
    project.metersPerPixel?.let { (y * project.planHeightPx * it).rounded() }

private fun Float.rounded(): Double = (this * 10_000.0).roundToInt() / 10_000.0

private fun isoTime(millis: Long): String = Instant.ofEpochMilli(millis).toString()

private fun csvCell(value: Any?): String {
    if (value !is String) return value?.toString().orEmpty()
    val text = if (value.isNotEmpty() && value[0] in FORMULA_STARTS) "'$value" else value
    val needsQuotes = text.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
    return if (needsQuotes) "\"${text.replace("\"", "\"\"")}\"" else text
}
