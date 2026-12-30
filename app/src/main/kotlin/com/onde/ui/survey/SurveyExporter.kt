package com.onde.ui.survey

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.core.app.ShareCompat
import androidx.core.content.FileProvider
import com.onde.R
import com.onde.data.Project
import com.onde.data.ProjectRepository
import com.onde.data.SurveyPointWithNearby
import com.onde.export.surveyCsv
import com.onde.export.surveyJson
import com.onde.heatmap.HeatmapEngine
import com.onde.heatmap.HeatmapMode
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val MAX_NAME_LENGTH = 40

/** Apps may still read a shared file long after the share sheet has closed. */
private const val KEEP_MS = DateUtils.DAY_IN_MILLIS

private val FileTime = DateTimeFormatter.ofPattern("yyyy-MM-dd HHmmss", Locale.ROOT)
private val UnsafeInFileNames = Regex("[^\\p{L}\\p{M}\\p{N} _-]")

enum class ExportFormat(val extension: String, val mimeType: String) {
    PNG("png", "image/png"),
    CSV("csv", "text/csv"),
    JSON("json", "application/json"),
}

class ExportedFile(val uri: Uri, val mimeType: String)

/** Writes surveys to files that can be shared with other apps. */
class SurveyExporter(
    private val context: Context,
    private val repository: ProjectRepository,
    private val engine: HeatmapEngine,
) {
    private val directory = File(context.cacheDir, "exports")

    /** Throws [IOException] when the floor plan can't be read or the file can't be written. */
    suspend fun export(
        format: ExportFormat,
        project: Project,
        points: List<SurveyPointWithNearby>,
        display: DisplaySettings,
    ): ExportedFile = withContext(Dispatchers.Default) {
        val file = createFile(project.name, format.extension)
        when (format) {
            ExportFormat.PNG -> writeImage(file, report(project, points, display))
            ExportFormat.CSV -> writeText(file, surveyCsv(project, points))
            ExportFormat.JSON -> writeText(file, surveyJson(project, points))
        }
        ExportedFile(FileProvider.getUriForFile(context, "${context.packageName}.files", file), format.mimeType)
    }

    private suspend fun report(
        project: Project,
        points: List<SurveyPointWithNearby>,
        display: DisplaySettings,
    ): Bitmap {
        val heatmap = engine.image(project, points, display.heatmap)
        val settings = display.heatmap
        val resources = context.resources
        val details = listOfNotNull(
            resources.getString(settings.mode.label),
            // Roaming zones always show every access point
            settings.bssid?.takeIf { settings.mode != HeatmapMode.ROAMING },
            DateUtils.formatDateTime(
                context,
                System.currentTimeMillis(),
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR,
            ),
        )
        val text = ReportText(
            title = project.name,
            details = details.joinToString(" · "),
            scaleEnds = heatmap.layer.scale?.let {
                resources.getString(settings.mode.scaleLabel, it.worst) to
                    resources.getString(settings.mode.scaleLabel, it.best)
            },
            stats = listOf(resources.getQuantityString(R.plurals.projects_pins, points.size, points.size)) +
                coverageStats(resources, project, heatmap),
        )
        val survey = ReportSurvey(
            planSize = Size(project.planWidthPx.toFloat(), project.planHeightPx.toFloat()),
            plan = repository.loadPlan(project),
            points = points,
            heatmap = heatmap,
            display = display,
        )
        return renderReport(text, survey, createFontFamilyResolver(context))
    }

    private suspend fun createFile(name: String, extension: String): File = withContext(Dispatchers.IO) {
        directory.mkdirs()
        val oldest = System.currentTimeMillis() - KEEP_MS
        directory.listFiles()?.filter { it.lastModified() < oldest }?.forEach { it.delete() }
        val safeName = name.replace(UnsafeInFileNames, "_").take(MAX_NAME_LENGTH).trim()
        File(directory, "$safeName ${LocalDateTime.now().format(FileTime)}.$extension".trim())
    }

    private suspend fun writeText(file: File, text: String) = withContext(Dispatchers.IO) { file.writeText(text) }

    private suspend fun writeImage(file: File, image: Bitmap) = withContext(Dispatchers.IO) {
        val isWritten = file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (!isWritten) throw IOException("Could not save the report")
    }
}

/** Opens the share sheet. */
fun Context.share(file: ExportedFile) {
    val intent: Intent = ShareCompat.IntentBuilder(this)
        .setType(file.mimeType)
        .setStream(file.uri)
        .createChooserIntent()
    startActivity(intent)
}
