package com.onde.ui.survey

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.onde.R
import com.onde.heatmap.ColorRamp
import com.onde.heatmap.HeatmapLayer
import com.onde.heatmap.HeatmapMode
import com.onde.wifi.WifiBand
import com.onde.wifi.WifiConnection

private const val GRADIENT_STOPS = 16

@get:StringRes
internal val HeatmapMode.label: Int
    get() = when (this) {
        HeatmapMode.SIGNAL -> R.string.mode_signal
        HeatmapMode.LINK_SPEED -> R.string.mode_link_speed
        HeatmapMode.ROAMING -> R.string.mode_roaming
        HeatmapMode.INTERFERENCE -> R.string.mode_interference
    }

/** Text for a value on the color scale. */
@get:StringRes
internal val HeatmapMode.scaleLabel: Int
    get() = when (this) {
        HeatmapMode.SIGNAL -> R.string.scale_dbm
        HeatmapMode.LINK_SPEED -> R.string.scale_mbps
        HeatmapMode.INTERFERENCE, HeatmapMode.ROAMING -> R.string.scale_percent
    }

internal fun rampColors(ramp: ColorRamp): List<Color> =
    List(GRADIENT_STOPS) { Color(ramp.colorAt(it / (GRADIENT_STOPS - 1f))) }

/** Dark enough to read text on, even over a white floor plan. */
val OverlayColor = Color.Black.copy(alpha = 0.8f)

@Composable
fun OverlayPill(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = OverlayColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            content = content,
        )
    }
}

/** The live connection. */
@Composable
fun HudPill(connection: WifiConnection?) {
    OverlayPill {
        if (connection == null) {
            Text(stringResource(R.string.connection_none))
        } else {
            Text(
                stringResource(R.string.signal_dbm, connection.rssiDbm),
                style = MaterialTheme.typography.titleLarge,
            )
            val details = listOfNotNull(
                WifiBand.of(connection.frequencyMhz)?.label,
                connection.txMbps?.let { stringResource(R.string.hud_link_speed, it) },
                connection.bssid,
            )
            Text(
                details.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun ModeChips(selected: HeatmapMode, onSelect: (HeatmapMode) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (mode in HeatmapMode.entries) {
            FilterChip(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                label = { Text(stringResource(mode.label)) },
            )
        }
    }
}

@Composable
fun Legend(layer: HeatmapLayer, settings: DisplaySettings, modifier: Modifier = Modifier) {
    val scale = layer.scale
    if (scale == null) {
        Row(
            modifier = modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            for (zone in layer.zones) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(Color(zone.color)))
                    LegendText(zone.bssid, Modifier.padding(start = 6.dp))
                }
            }
        }
        return
    }
    val label = settings.heatmap.mode.scaleLabel
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendText(stringResource(label, scale.worst))
        GradientBar(settings.heatmap.ramp, Modifier.weight(1f))
        LegendText(stringResource(label, scale.best))
    }
}

@Composable
private fun GradientBar(ramp: ColorRamp, modifier: Modifier) {
    val brush = remember(ramp) { Brush.horizontalGradient(rampColors(ramp)) }
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(brush))
}

@Composable
private fun LegendText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
