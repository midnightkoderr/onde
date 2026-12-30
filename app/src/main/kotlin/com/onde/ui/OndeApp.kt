package com.onde.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.lifecycle.viewmodel.compose.viewModel
import com.onde.OndeApplication
import com.onde.ui.projects.ProjectsScreen
import com.onde.ui.projects.ProjectsViewModel
import com.onde.ui.sketch.SketchScreen
import com.onde.ui.sketch.SketchViewModel
import com.onde.ui.survey.SurveyScreen
import com.onde.ui.survey.SurveyViewModel
import com.onde.ui.telemetry.TelemetryScreen

private enum class Place { PROJECTS, TELEMETRY, SURVEY, SKETCH }

private data class Screen(val place: Place, val projectId: Long = 0) {
    val key: String get() = "$place $projectId"
}

private val BackStackSaver = listSaver<SnapshotStateList<Screen>, String>(
    save = { stack -> stack.map { it.key } },
    restore = { keys ->
        keys.map { key ->
            val (place, projectId) = key.split(' ')
            Screen(Place.valueOf(place), projectId.toLong())
        }.toMutableStateList()
    },
)

@Composable
fun OndeApp(app: OndeApplication) {
    val stack = rememberSaveable(saver = BackStackSaver) { mutableStateListOf(Screen(Place.PROJECTS)) }
    val screenStates = rememberSaveableStateHolder()

    fun open(place: Place, projectId: Long = 0) {
        val screen = Screen(place, projectId)
        // A second tap can arrive before the first one has changed the screen
        if (stack.last() != screen) stack.add(screen)
    }

    fun close(screen: Screen) {
        if (stack.size > 1 && stack.last() == screen) {
            stack.removeAt(stack.lastIndex)
            screenStates.removeState(screen.key)
        }
    }

    val screen = stack.last()
    BackHandler(enabled = stack.size > 1) { close(screen) }
    screenStates.SaveableStateProvider(screen.key) {
        when (screen.place) {
            Place.PROJECTS -> ProjectsScreen(
                viewModel = viewModel { ProjectsViewModel(app.projects, app.planImporter) },
                onOpen = { open(Place.SURVEY, it) },
                onCreated = { project ->
                    open(Place.SURVEY, project.id)
                    if (project.isSketch) open(Place.SKETCH, project.id)
                },
                onOpenTelemetry = { open(Place.TELEMETRY) },
            )
            Place.TELEMETRY -> TelemetryScreen(app.wifiTelemetry, onBack = { close(screen) })
            Place.SURVEY -> SurveyScreen(
                viewModel = viewModel(key = screen.key) {
                    SurveyViewModel(
                        projectId = screen.projectId,
                        repository = app.projects,
                        surveyDao = app.database.surveyDao(),
                        engine = app.heatmapEngine,
                        exporter = app.exporter,
                        stepSensor = app.stepSensor,
                        wifi = app.wifiTelemetry,
                    )
                },
                onBack = { close(screen) },
                onEditSketch = { open(Place.SKETCH, screen.projectId) },
            )
            Place.SKETCH -> SketchScreen(
                viewModel = viewModel(key = screen.key) { SketchViewModel(screen.projectId, app.projects) },
                onBack = { close(screen) },
            )
        }
    }
}
