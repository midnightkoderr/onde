package com.onde.ui.telemetry

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.onde.R
import com.onde.heatmap.zoneColor
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiBand
import kotlin.math.roundToInt

private const val FLOOR_DBM = -100f
private const val CEILING_DBM = -20f
private val GRID_DBM = listOf(-80, -60, -40)

/** Wide bands scroll sideways instead of squeezing their channels together. */
private val MinWidthPerMhz = 1.2.dp
private val GraphHeight = 280.dp

private val WifiBand.range: IntRange
    get() = when (this) {
        WifiBand.GHZ_2_4 -> 2395..2500
        WifiBand.GHZ_5 -> 5150..5905
        WifiBand.GHZ_6 -> 5925..7125
    }

private val WifiBand.labelledChannels: List<Int>
    get() = when (this) {
        WifiBand.GHZ_2_4 -> (1..14).toList()
        WifiBand.GHZ_5 -> (36..64 step 8) + (100..144 step 8) + (149..177 step 8)
        WifiBand.GHZ_6 -> (1..233 step 16).toList()
    }

/** Turns frequencies and signal levels into positions on the canvas. */
private class GraphArea(private val band: WifiBand, private val width: Float, val height: Float) {
    fun x(frequencyMhz: Float) = (frequencyMhz - band.range.first) / (band.range.last - band.range.first) * width

    fun y(dbm: Float) = (CEILING_DBM - dbm) / (CEILING_DBM - FLOOR_DBM) * height
}

/** One arc per access point: as wide as its channel and as high as its signal. */
@Composable
fun ChannelGraph(band: WifiBand, accessPoints: List<AccessPoint>, ownBssid: String?, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val accent = MaterialTheme.colorScheme.primary
    val hidden = stringResource(R.string.network_hidden)
    val description = stringResource(R.string.channels_graph, band.label, accessPoints.size)
    val axisHeight = with(LocalDensity.current) { labelStyle.lineHeight.toDp() } + 8.dp

    val channels = remember(band, labelStyle, measurer) {
        band.labelledChannels.map { band.frequencyOf(it) to measurer.measure("$it", labelStyle) }
    }
    val levels = remember(labelStyle, measurer) { GRID_DBM.map { it to measurer.measure("$it", labelStyle) } }
    // The own arc is drawn last, on top of the others
    val arcs = remember(accessPoints, ownBssid, labelStyle, measurer) {
        accessPoints.sortedBy { it.bssid == ownBssid }.map { it to measurer.measure(it.ssid ?: hidden, labelStyle) }
    }

    val scroll = rememberScrollState()
    val ownCenter = accessPoints.find { it.bssid == ownBssid }?.centerFrequencyMhz
    LaunchedEffect(band, ownCenter, scroll.maxValue) {
        // The maximum is a placeholder until the graph has been laid out
        if (ownCenter == null || scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val contentWidth = scroll.maxValue + scroll.viewportSize
        val center = GraphArea(band, contentWidth.toFloat(), 0f).x(ownCenter.toFloat())
        scroll.scrollTo((center - scroll.viewportSize / 2f).roundToInt().coerceIn(0, scroll.maxValue))
    }

    BoxWithConstraints(modifier.fillMaxWidth().height(GraphHeight).semantics { contentDescription = description }) {
        val graphWidth = max(maxWidth, MinWidthPerMhz * (band.range.last - band.range.first))
        Box(Modifier.horizontalScroll(scroll)) {
            Canvas(Modifier.width(graphWidth).fillMaxHeight().clipToBounds()) {
                val area = GraphArea(band, size.width, size.height - axisHeight.toPx())
                for (level in GRID_DBM) drawGridLine(area.y(level.toFloat()), gridColor)
                drawGridLine(area.height, labelColor)
                for ((frequency, label) in channels) {
                    val left = area.x(frequency.toFloat()) - label.size.width / 2f
                    drawText(label, labelColor, Offset(left, area.height + 4.dp.toPx()))
                }
                for ((accessPoint) in arcs) {
                    val isOwn = accessPoint.bssid == ownBssid
                    drawArc(area, accessPoint, if (isOwn) accent else accessPoint.color, isOwn)
                }
                drawNames(area, arcs, ownBssid, accent)
            }
        }
        // Stays in place while the graph scrolls
        Canvas(Modifier.width(maxWidth).fillMaxHeight()) {
            val area = GraphArea(band, size.width, size.height - axisHeight.toPx())
            for ((level, label) in levels) {
                drawText(label, labelColor, Offset(2.dp.toPx(), area.y(level.toFloat()) - label.size.height))
            }
        }
    }
}

/** Stays the same from scan to scan. */
private val AccessPoint.color: Color get() = Color(zoneColor(bssid.hashCode() and Int.MAX_VALUE))

private fun DrawScope.drawGridLine(y: Float, color: Color) =
    drawLine(color, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())

private fun DrawScope.drawArc(area: GraphArea, accessPoint: AccessPoint, color: Color, isOwn: Boolean) {
    val center = accessPoint.centerFrequencyMhz.toFloat()
    val halfWidth = accessPoint.channelWidthMhz / 2f
    val peak = area.y(accessPoint.rssiDbm.toFloat().coerceIn(FLOOR_DBM, CEILING_DBM))
    val arc = Path().apply {
        moveTo(area.x(center - halfWidth), area.height)
        // The curve reaches half as high as its control point
        quadraticTo(area.x(center), 2 * peak - area.height, area.x(center + halfWidth), area.height)
    }
    drawPath(arc, color.copy(alpha = if (isOwn) 0.3f else 0.12f))
    drawPath(arc, color, style = Stroke((if (isOwn) 3.dp else 1.5.dp).toPx()))
}

/** Writes each name above its arc, unless a stronger access point already has a name there. */
private fun DrawScope.drawNames(
    area: GraphArea,
    arcs: List<Pair<AccessPoint, TextLayoutResult>>,
    ownBssid: String?,
    accent: Color,
) {
    val taken = ArrayList<Rect>()
    val byImportance = arcs.sortedWith(compareBy({ it.first.bssid != ownBssid }, { -it.first.rssiDbm }))
    for ((accessPoint, name) in byImportance) {
        val nameSize = Size(name.size.width.toFloat(), name.size.height.toFloat())
        val left = (area.x(accessPoint.centerFrequencyMhz.toFloat()) - nameSize.width / 2)
            .coerceIn(0f, (size.width - nameSize.width).coerceAtLeast(0f))
        val top = (area.y(accessPoint.rssiDbm.toFloat()) - nameSize.height - 2.dp.toPx())
            .coerceIn(0f, area.height - nameSize.height)
        val place = Rect(Offset(left, top), nameSize)
        if (taken.any { it.overlaps(place) }) continue
        taken += place
        drawText(name, if (accessPoint.bssid == ownBssid) accent else accessPoint.color, place.topLeft)
    }
}
