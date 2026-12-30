package com.onde.ui.survey

import androidx.annotation.StringRes
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onde.R
import com.onde.data.Project
import com.onde.data.ProjectRepository
import com.onde.data.SurveyDao
import com.onde.data.SurveyPoint
import com.onde.data.SurveyPointWithNearby
import com.onde.heatmap.HeatmapEngine
import com.onde.heatmap.HeatmapLayer
import com.onde.heatmap.HeatmapSettings
import com.onde.heatmap.signalDropPerMeter
import com.onde.heatmap.toBitmap
import com.onde.plan.FloorPlan
import com.onde.steps.DeadReckoning
import com.onde.steps.StepGuide
import com.onde.steps.StepSensor
import com.onde.wifi.WifiTelemetryRepository
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val STOP_DELAY_MS = 5_000L

data class DisplaySettings(
    val heatmap: HeatmapSettings = HeatmapSettings(),
    val opacity: Float = 0.6f,
    val hasContours: Boolean = false,
)

/** A heatmap ready to draw. */
class HeatmapImage(val layer: HeatmapLayer, val bitmap: ImageBitmap, val dropPerMeter: Float?)

internal suspend fun HeatmapEngine.image(
    project: Project,
    points: List<SurveyPointWithNearby>,
    settings: HeatmapSettings,
): HeatmapImage {
    val layer = compute(project, points, settings)
    return HeatmapImage(layer, layer.toBitmap().asImageBitmap(), signalDropPerMeter(project, points, settings.bssid))
}

private sealed interface Change {
    data class Added(val id: Long) : Change

    data class Moved(val id: Long, val fromX: Float, val fromY: Float) : Change

    data class Deleted(val pin: SurveyPointWithNearby) : Change
}

@OptIn(ExperimentalCoroutinesApi::class)
class SurveyViewModel(
    private val projectId: Long,
    private val repository: ProjectRepository,
    private val surveyDao: SurveyDao,
    private val engine: HeatmapEngine,
    private val exporter: SurveyExporter,
    private val stepSensor: StepSensor,
    private val wifi: WifiTelemetryRepository,
) : ViewModel() {
    val telemetry = wifi.telemetry
    val project: StateFlow<Project?> = repository.observe(projectId).state(null)
    val points: StateFlow<List<SurveyPointWithNearby>> = surveyDao.observePoints(projectId).state(emptyList())

    private val mutableDisplay = MutableStateFlow(DisplaySettings())
    val display: StateFlow<DisplaySettings> = mutableDisplay.asStateFlow()

    /** Null without pins. */
    val heatmap: StateFlow<HeatmapImage?> = combine(
        project.filterNotNull(),
        points,
        display.map { it.heatmap }.distinctUntilChanged(),
        ::Triple,
    ).mapLatest { (project, points, settings) ->
        if (points.isEmpty()) null else engine.image(project, points, settings)
    }.flowOn(Dispatchers.Default).state(null)

    private val changes = MutableStateFlow(emptyList<Change>())
    val canUndo: StateFlow<Boolean> = changes.map { it.isNotEmpty() }.state(false)

    private val mutableMessage = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = mutableMessage.asStateFlow()

    private var exportJob: Job? = null
    private val mutableExported = MutableStateFlow<ExportedFile?>(null)

    /** A finished export that still has to be shared. */
    val exported: StateFlow<ExportedFile?> = mutableExported.asStateFlow()

    // Only used on the main thread
    private val reckoning = DeadReckoning()
    val hasStepSensor: Boolean = stepSensor.isAvailable
    private val mutableStepAssist = MutableStateFlow(false)
    val isStepAssistOn: StateFlow<Boolean> = mutableStepAssist.asStateFlow()

    /** Null while step assist is off or doesn't know the position yet. */
    val guide: StateFlow<StepGuide?> = mutableStepAssist
        .flatMapLatest { if (it) guides() else flowOf(null) }
        .state(null)

    suspend fun loadPlan(project: Project): FloorPlan? = try {
        repository.loadPlan(project)
    } catch (_: IOException) {
        showMessage(R.string.survey_plan_failed)
        null
    }

    fun refreshAccess() = wifi.refreshAccess()

    /** [x] and [y] go from 0 to 1 across the floor plan. */
    fun addPin(x: Float, y: Float) {
        val project = project.value ?: return
        val reading = telemetry.value
        reckoning.onTap(Offset(x * project.planWidthPx, y * project.planHeightPx))
        val connection = reading.connection
        if (connection == null) {
            showMessage(R.string.survey_no_connection)
            return
        }
        val point = SurveyPoint(
            projectId = projectId,
            x = x,
            y = y,
            recordedAt = System.currentTimeMillis(),
            connection = connection,
        )
        viewModelScope.launch {
            val id = surveyDao.insert(point, reading.scan.accessPoints)
            changes.update { it + Change.Added(id) }
        }
    }

    fun movePin(pin: SurveyPoint, x: Float, y: Float) {
        viewModelScope.launch {
            surveyDao.move(pin.id, x, y)
            changes.update { it + Change.Moved(pin.id, pin.x, pin.y) }
        }
    }

    fun deletePin(pin: SurveyPointWithNearby) {
        viewModelScope.launch {
            surveyDao.delete(pin.point.id)
            changes.update { it + Change.Deleted(pin) }
        }
    }

    fun undo() {
        val change = changes.value.lastOrNull() ?: return
        changes.update { it.dropLast(1) }
        viewModelScope.launch {
            when (change) {
                is Change.Added -> surveyDao.delete(change.id)
                is Change.Moved -> surveyDao.move(change.id, change.fromX, change.fromY)
                is Change.Deleted -> surveyDao.insert(change.pin.point, change.pin.nearby.map { it.accessPoint })
            }
        }
    }

    fun setScale(metersPerPixel: Float) {
        viewModelScope.launch { repository.setScale(projectId, metersPerPixel) }
    }

    fun updateDisplay(change: (DisplaySettings) -> DisplaySettings) = mutableDisplay.update(change)

    fun updateHeatmap(change: (HeatmapSettings) -> HeatmapSettings) =
        updateDisplay { it.copy(heatmap = change(it.heatmap)) }

    fun export(format: ExportFormat) {
        val project = project.value ?: return
        if (exportJob?.isActive == true) return
        exportJob = viewModelScope.launch {
            try {
                mutableExported.value = exporter.export(format, project, points.value, display.value)
            } catch (_: IOException) {
                showMessage(R.string.export_failed)
            }
        }
    }

    fun onShared() {
        mutableExported.value = null
    }

    fun setStepAssist(isOn: Boolean) {
        mutableStepAssist.value = isOn
    }

    fun showMessage(@StringRes message: Int) {
        mutableMessage.value = message
    }

    fun onMessageShown() {
        mutableMessage.value = null
    }

    private fun guides(): Flow<StepGuide?> = stepSensor.readings()
        .map { reading ->
            if (reading.isStep) reckoning.onStep(reading.azimuth)
            reckoning.guide(reading.azimuth)
        }
        .onStart {
            // Steps weren't counted until now
            reckoning.loseTrack()
            emit(null)
        }

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_DELAY_MS), initial)
}
