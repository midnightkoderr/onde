package com.onde.ui.survey

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onde.R
import com.onde.data.Project
import com.onde.data.SurveyPointWithNearby
import com.onde.data.isSketch
import com.onde.plan.FloorPlan
import com.onde.ui.canvas.ViewportState
import com.onde.ui.common.ActionIcon
import com.onde.ui.common.BackButton
import com.onde.ui.common.SecondaryText
import com.onde.ui.telemetry.WifiAccessCard

/** Shorter lines, in plan pixels, can't give a usable scale. */
private const val MIN_LINE_LENGTH = 1f

@Composable
fun SurveyScreen(viewModel: SurveyViewModel, onBack: () -> Unit, onEditSketch: () -> Unit) {
    val project by viewModel.project.collectAsStateWithLifecycle()
    var isCalibrating by rememberSaveable { mutableStateOf(false) }
    KeepScreenOn()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshAccess()
        onPauseOrDispose { }
    }

    val current = project ?: return
    val plan by produceState<FloorPlan?>(null, current.planFile) { value = viewModel.loadPlan(current) }
    val viewport = remember(current.planWidthPx, current.planHeightPx) {
        ViewportState(Size(current.planWidthPx.toFloat(), current.planHeightPx.toFloat()))
    }
    if (isCalibrating) {
        CalibrationMode(
            viewport = viewport,
            plan = plan,
            onSave = {
                viewModel.setScale(it)
                isCalibrating = false
            },
            onClose = { isCalibrating = false },
        )
    } else {
        SurveyMode(
            viewModel = viewModel,
            project = current,
            plan = plan,
            viewport = viewport,
            onBack = onBack,
            onEditSketch = onEditSketch,
            onCalibrate = { isCalibrating = true },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SurveyMode(
    viewModel: SurveyViewModel,
    project: Project,
    plan: FloorPlan?,
    viewport: ViewportState,
    onBack: () -> Unit,
    onEditSketch: () -> Unit,
    onCalibrate: () -> Unit,
) {
    val points by viewModel.points.collectAsStateWithLifecycle()
    val heatmap by viewModel.heatmap.collectAsStateWithLifecycle()
    val display by viewModel.display.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val isStepAssistOn by viewModel.isStepAssistOn.collectAsStateWithLifecycle()
    // Changes many times a second, so only the canvas reads its value
    val guide = viewModel.guide.collectAsStateWithLifecycle()
    val needsAlignment by remember(guide) { derivedStateOf { guide.value == null } }

    var inspectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isLayersOpen by rememberSaveable { mutableStateOf(false) }
    var isThrottleInfoOpen by rememberSaveable { mutableStateOf(false) }
    var isExportOpen by rememberSaveable { mutableStateOf(false) }
    val exported by viewModel.exported.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(exported) {
        exported?.let {
            context.share(it)
            viewModel.onShared()
        }
    }
    val snackbars = remember { SnackbarHostState() }
    val messageText = message?.let { stringResource(it) }
    LaunchedEffect(messageText) {
        if (messageText != null) {
            snackbars.showSnackbar(messageText)
            viewModel.onMessageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(project.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    ActionIcon(R.drawable.ic_undo, R.string.action_undo, viewModel::undo, enabled = canUndo)
                    ActionIcon(R.drawable.ic_layers, R.string.survey_layers, { isLayersOpen = true })
                    SurveyMenu(
                        isSketch = project.isSketch,
                        hasStepAssist = viewModel.hasStepSensor,
                        isStepAssistOn = isStepAssistOn,
                        onStepAssistChange = viewModel::setStepAssist,
                        onStepAssistDenied = { viewModel.showMessage(R.string.survey_step_assist_denied) },
                        onEditSketch = onEditSketch,
                        onCalibrate = onCalibrate,
                        onResetView = viewport::reset,
                        onExport = if (points.isEmpty()) null else ({ isExportOpen = true }),
                    )
                },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().padding(vertical = 8.dp)) {
                val layer = heatmap?.layer
                if (layer == null) {
                    SecondaryText(stringResource(R.string.survey_hint), Modifier.padding(horizontal = 16.dp))
                } else {
                    Legend(layer, display, Modifier.padding(horizontal = 16.dp))
                }
                ModeChips(display.heatmap.mode, { mode -> viewModel.updateHeatmap { it.copy(mode = mode) } })
            }
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { insets ->
        Box(Modifier.fillMaxSize().padding(insets)) {
            SurveyCanvas(
                state = viewport,
                plan = plan,
                points = points,
                heatmap = heatmap,
                display = display,
                guide = guide,
                accent = MaterialTheme.colorScheme.primary,
                actions = remember(viewModel) {
                    SurveyActions(viewModel::addPin, viewModel::movePin, onInspect = { inspectedId = it })
                },
                modifier = Modifier.fillMaxSize(),
            )
            Column(
                modifier = Modifier.fillMaxWidth().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HudPill(telemetry.connection)
                if (telemetry.scan.isThrottled) {
                    AssistChip(
                        onClick = { isThrottleInfoOpen = true },
                        label = { Text(stringResource(R.string.survey_throttled)) },
                        colors = AssistChipDefaults.assistChipColors(containerColor = OverlayColor),
                    )
                }
                if (isStepAssistOn && needsAlignment) {
                    OverlayPill { SecondaryText(stringResource(R.string.survey_step_assist_hint)) }
                }
                WifiAccessCard(telemetry.access, onAccessChanged = viewModel::refreshAccess)
            }
        }
    }

    points.find { it.point.id == inspectedId }?.let { pin ->
        PinSheet(
            pin = pin,
            onDelete = {
                viewModel.deletePin(pin)
                inspectedId = null
            },
            onDismiss = { inspectedId = null },
        )
    }
    if (isLayersOpen) {
        LayersSheet(
            project = project,
            display = display,
            heatmap = heatmap,
            accessPoints = remember(points) { ownAccessPoints(points) },
            onDisplayChange = viewModel::updateDisplay,
            onDismiss = { isLayersOpen = false },
        )
    }
    if (isExportOpen) {
        ExportSheet(
            onExport = {
                viewModel.export(it)
                isExportOpen = false
            },
            onDismiss = { isExportOpen = false },
        )
    }
    if (isThrottleInfoOpen) {
        AlertDialog(
            onDismissRequest = { isThrottleInfoOpen = false },
            title = { Text(stringResource(R.string.survey_throttled_title)) },
            text = { Text(stringResource(R.string.scan_throttled)) },
            confirmButton = {
                TextButton(onClick = { isThrottleInfoOpen = false }) { Text(stringResource(R.string.action_ok)) }
            },
        )
    }
}

/** [onExport] is null while there is nothing to export. */
@Composable
private fun SurveyMenu(
    isSketch: Boolean,
    hasStepAssist: Boolean,
    isStepAssistOn: Boolean,
    onStepAssistChange: (Boolean) -> Unit,
    onStepAssistDenied: () -> Unit,
    onEditSketch: () -> Unit,
    onCalibrate: () -> Unit,
    onResetView: () -> Unit,
    onExport: (() -> Unit)?,
) {
    val context = LocalContext.current
    var isOpen by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        if (isGranted) onStepAssistChange(true) else onStepAssistDenied()
    }

    @Composable
    fun Item(label: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(label)) },
        onClick = {
            isOpen = false
            onClick()
        },
    )

    Box {
        ActionIcon(R.drawable.ic_more, R.string.action_more, { isOpen = true })
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            Item(R.string.survey_reset_view, onResetView)
            if (onExport != null) Item(R.string.survey_export, onExport)
            // Sketches are drawn to scale
            if (isSketch) {
                Item(R.string.survey_edit_sketch, onEditSketch)
            } else {
                Item(R.string.survey_calibrate, onCalibrate)
            }
            if (isStepAssistOn) {
                Item(R.string.survey_step_assist_off) { onStepAssistChange(false) }
            } else if (hasStepAssist) {
                Item(R.string.survey_step_assist_on) {
                    val permission = Manifest.permission.ACTIVITY_RECOGNITION
                    if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
                        onStepAssistChange(true)
                    } else {
                        launcher.launch(permission)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalibrationMode(
    viewport: ViewportState,
    plan: FloorPlan?,
    onSave: (metersPerPixel: Float) -> Unit,
    onClose: () -> Unit,
) {
    val line = remember { mutableStateOf<CalibrationLine?>(null) }
    var isDialogOpen by remember { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.survey_calibrate)) },
                navigationIcon = { BackButton(onClose) },
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier.navigationBarsPadding().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SecondaryText(stringResource(R.string.calibrate_hint), Modifier.weight(1f))
                OutlinedButton(
                    onClick = { isDialogOpen = true },
                    enabled = (line.value?.length ?: 0f) >= MIN_LINE_LENGTH,
                ) { Text(stringResource(R.string.calibrate_set)) }
            }
        },
    ) { insets ->
        CalibrationCanvas(
            state = viewport,
            plan = plan,
            line = line,
            accent = MaterialTheme.colorScheme.primary,
            modifier = Modifier.fillMaxSize().padding(insets),
        )
    }
    val drawn = line.value
    if (isDialogOpen && drawn != null) {
        CalibrationDialog(onSave = { onSave(it / drawn.length) }, onDismiss = { isDialogOpen = false })
    }
}

/** Every access point of the surveyed networks, including mesh nodes the phone never connected to. */
private fun ownAccessPoints(points: List<SurveyPointWithNearby>): List<String> {
    val networks = points.mapNotNull { it.point.connection.ssid }.toSet()
    val connected = points.mapNotNull { it.point.connection.bssid }
    val nearby = points.flatMap { it.nearby }.map { it.accessPoint }.filter { it.ssid in networks }.map { it.bssid }
    return (connected + nearby).distinct()
}

/** The user walks with the phone in hand and rarely touches it. */
@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}
