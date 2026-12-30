package com.onde.ui.survey

import android.content.res.Resources
import android.text.format.DateUtils
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.onde.R
import com.onde.data.Project
import com.onde.data.SurveyPointWithNearby
import com.onde.heatmap.ColorRamp
import com.onde.heatmap.HeatmapSettings
import com.onde.plan.DistanceUnit
import com.onde.plan.parseDistance
import com.onde.ui.common.FormDialog
import com.onde.ui.common.SecondaryText
import com.onde.ui.common.TextInput
import com.onde.ui.common.UnitChips
import com.onde.ui.common.radioSummary
import com.onde.wifi.signalQuality
import kotlin.math.roundToInt

private val OpacityRange = 0.2f..0.9f
private val RadiusRange = 1f..20f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
fun PinSheet(pin: SurveyPointWithNearby, onDelete: () -> Unit, onDismiss: () -> Unit) {
    val connection = pin.point.connection
    Sheet(onDismiss) {
        Text(
            stringResource(R.string.connection_signal, connection.rssiDbm, signalQuality(connection.rssiDbm)),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(connection.ssid ?: stringResource(R.string.network_name_unavailable))
        connection.bssid?.let { SecondaryText(it) }
        SecondaryText(radioSummary(connection.frequencyMhz, connection.channelWidthMhz, connection.standard))
        connection.txMbps?.let { SecondaryText(stringResource(R.string.connection_tx, it)) }
        connection.rxMbps?.let { SecondaryText(stringResource(R.string.connection_rx, it)) }
        SecondaryText(stringResource(R.string.pin_nearby, pin.nearby.size))
        SecondaryText(
            DateUtils.formatDateTime(
                LocalContext.current,
                pin.point.recordedAt,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME,
            ),
        )
        SecondaryText(stringResource(R.string.pin_hint))
        OutlinedButton(onClick = onDelete) { Text(stringResource(R.string.action_delete)) }
    }
}

@Composable
fun LayersSheet(
    project: Project,
    display: DisplaySettings,
    heatmap: HeatmapImage?,
    accessPoints: List<String>,
    onDisplayChange: ((DisplaySettings) -> DisplaySettings) -> Unit,
    onDismiss: () -> Unit,
) {
    val settings = display.heatmap
    fun change(update: (HeatmapSettings) -> HeatmapSettings) =
        onDisplayChange { it.copy(heatmap = update(it.heatmap)) }

    Sheet(onDismiss) {
        SheetTitle(stringResource(R.string.layers_colors))
        ChipRow {
            for (ramp in ColorRamp.entries) {
                val label = when (ramp) {
                    ColorRamp.CLASSIC -> R.string.ramp_classic
                    ColorRamp.VIRIDIS -> R.string.ramp_viridis
                    ColorRamp.INFERNO -> R.string.ramp_inferno
                }
                FilterChip(
                    selected = ramp == settings.ramp,
                    onClick = { change { it.copy(ramp = ramp) } },
                    label = { Text(stringResource(label)) },
                )
            }
        }
        Text(stringResource(R.string.layers_opacity, (display.opacity * 100).roundToInt()))
        Slider(
            value = display.opacity,
            onValueChange = { value -> onDisplayChange { it.copy(opacity = value) } },
            valueRange = OpacityRange,
        )
        if (project.metersPerPixel == null) {
            SecondaryText(stringResource(R.string.layers_radius_needs_scale))
        } else {
            Text(stringResource(R.string.layers_radius, settings.radiusMeters))
            Slider(
                value = settings.radiusMeters,
                // Whole meters, so that small finger movements don't interpolate again
                onValueChange = { value -> change { it.copy(radiusMeters = value.roundToInt().toFloat()) } },
                valueRange = RadiusRange,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.layers_contours), Modifier.weight(1f))
            Switch(
                checked = display.hasContours,
                onCheckedChange = { isOn -> onDisplayChange { it.copy(hasContours = isOn) } },
            )
        }
        if (accessPoints.isNotEmpty()) {
            SheetTitle(stringResource(R.string.layers_access_point))
            ChipRow {
                FilterChip(
                    selected = settings.bssid == null,
                    onClick = { change { it.copy(bssid = null) } },
                    label = { Text(stringResource(R.string.layers_all_access_points)) },
                )
                for (bssid in accessPoints) {
                    FilterChip(
                        selected = bssid == settings.bssid,
                        onClick = { change { it.copy(bssid = bssid) } },
                        label = { Text(bssid) },
                    )
                }
            }
        }
        if (heatmap != null) Coverage(project, heatmap)
    }
}

@Composable
private fun Coverage(project: Project, heatmap: HeatmapImage) {
    SheetTitle(stringResource(R.string.layers_coverage))
    coverageStats(LocalResources.current, project, heatmap).forEach { SecondaryText(it) }
}

/** Areas in square meters, or as a share of the floor plan while it has no scale. */
internal fun coverageStats(resources: Resources, project: Project, heatmap: HeatmapImage): List<String> {
    val layer = heatmap.layer
    val metersPerPixel = project.metersPerPixel
        ?: return listOfNotNull(
            resources.getString(R.string.stats_covered_share, layer.coveredShare * 100),
            layer.deadZoneShare?.let { resources.getString(R.string.stats_dead_zone_share, it * 100) },
        )
    val area = project.planWidthPx * metersPerPixel * project.planHeightPx * metersPerPixel
    return listOfNotNull(
        resources.getString(R.string.stats_covered, layer.coveredShare * area),
        layer.deadZoneShare?.let { resources.getString(R.string.stats_dead_zone, it * area) },
        heatmap.dropPerMeter?.let { resources.getString(R.string.stats_drop, it) },
    )
}

@Composable
fun ExportSheet(onExport: (ExportFormat) -> Unit, onDismiss: () -> Unit) {
    Sheet(onDismiss) {
        SheetTitle(stringResource(R.string.survey_export))
        for (format in ExportFormat.entries) {
            val (title, description) = when (format) {
                ExportFormat.PNG -> R.string.export_png to R.string.export_png_description
                ExportFormat.CSV -> R.string.export_csv to R.string.export_csv_description
                ExportFormat.JSON -> R.string.export_json to R.string.export_json_description
            }
            OutlinedCard(onClick = { onExport(format) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(title))
                    SecondaryText(stringResource(description))
                }
            }
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) { content() }
}

@Composable
fun CalibrationDialog(onSave: (meters: Float) -> Unit, onDismiss: () -> Unit) {
    var length by rememberSaveable { mutableStateOf("") }
    var unit by rememberSaveable { mutableStateOf(DistanceUnit.METERS) }
    val meters = parseDistance(length, unit)
    FormDialog(
        title = stringResource(R.string.calibrate_title),
        confirm = stringResource(R.string.action_save),
        onConfirm = if (meters == null) null else ({ onSave(meters) }),
        onDismiss = onDismiss,
    ) {
        TextInput(length, { length = it }, stringResource(R.string.calibrate_length), KeyboardType.Decimal)
        UnitChips(unit, { unit = it })
    }
}
