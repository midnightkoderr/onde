package com.onde

import android.app.Application
import com.onde.data.OndeDatabase
import com.onde.data.ProjectRepository
import com.onde.heatmap.HeatmapEngine
import com.onde.plan.PlanImporter
import com.onde.steps.StepSensor
import com.onde.ui.survey.SurveyExporter
import com.onde.wifi.WifiTelemetryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Holds the objects that live as long as the app. */
class OndeApplication : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database by lazy { OndeDatabase.create(this) }
    val projects by lazy { ProjectRepository(this, database.projectDao()) }
    val planImporter by lazy { PlanImporter(this) }
    val heatmapEngine by lazy { HeatmapEngine() }
    val exporter by lazy { SurveyExporter(this, projects, heatmapEngine) }
    val stepSensor by lazy { StepSensor(this) }
    val wifiTelemetry by lazy { WifiTelemetryRepository(this, scope) }
}
