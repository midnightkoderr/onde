package com.onde.heatmap

import com.onde.data.Project
import com.onde.data.SurveyPointWithNearby
import kotlin.math.hypot

private const val MIN_PINS = 3

/**
 * How many dB the signal loses per meter: the slope of a line fitted through signal over distance
 * from the strongest pin. Uses the access point [bssid], or the one most pins were connected to.
 * Null without a scale, with too few pins, or when the signal doesn't fall with distance.
 */
fun signalDropPerMeter(project: Project, points: List<SurveyPointWithNearby>, bssid: String?): Float? {
    val metersPerPixel = project.metersPerPixel ?: return null
    val source = bssid
        ?: points.mapNotNull { it.point.connection.bssid }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        ?: return null
    val signals = points.mapNotNull { pin -> pin.valueFor(HeatmapMode.SIGNAL, source)?.let { pin.point to it } }
    if (signals.size < MIN_PINS) return null

    val origin = signals.maxBy { it.second }.first
    val distances = signals.map { (point) ->
        metersPerPixel * hypot(
            (point.x - origin.x) * project.planWidthPx,
            (point.y - origin.y) * project.planHeightPx,
        )
    }
    val meanDistance = distances.average()
    val meanSignal = signals.map { it.second }.average()
    var covariance = 0.0
    var variance = 0.0
    signals.forEachIndexed { i, (_, signal) ->
        covariance += (distances[i] - meanDistance) * (signal - meanSignal)
        variance += (distances[i] - meanDistance) * (distances[i] - meanDistance)
    }
    if (variance == 0.0) return null
    return (-covariance / variance).toFloat().takeIf { it > 0f }
}
