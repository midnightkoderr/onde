package com.onde.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.ui.graphics.asImageBitmap
import com.onde.plan.CELL_METERS
import com.onde.plan.CELL_PX
import com.onde.plan.FloorPlan
import com.onde.plan.Sketch
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val SKETCH_SUFFIX = ".sketch"
private const val IMAGE_SUFFIX = ".webp"
private const val IMAGE_QUALITY = 95

val Project.isSketch: Boolean get() = planFile?.endsWith(SKETCH_SUFFIX) == true

/** Projects together with their floor plan files. */
class ProjectRepository(context: Context, private val dao: ProjectDao) {
    private val plansDir = File(context.filesDir, "plans")

    // Runs in the order of the calls, so a plan loaded right after an edit already contains it
    private val fileLock = Mutex()

    fun observeSummaries(): Flow<List<ProjectSummary>> = dao.observeSummaries()

    fun observe(id: Long): Flow<Project?> = dao.observe(id)

    suspend fun rename(id: Long, name: String) = dao.rename(id, name)

    suspend fun setScale(id: Long, metersPerPixel: Float) = dao.setScale(id, metersPerPixel)

    suspend fun createFromImage(name: String, image: Bitmap): Long {
        val project = Project(
            name = name,
            createdAt = System.currentTimeMillis(),
            planFile = "${UUID.randomUUID()}$IMAGE_SUFFIX",
            planWidthPx = image.width,
            planHeightPx = image.height,
            metersPerPixel = null,
        )
        return create(project) { file ->
            val isWritten = file.outputStream().use {
                image.compress(Bitmap.CompressFormat.WEBP_LOSSY, IMAGE_QUALITY, it)
            }
            if (!isWritten) throw IOException("Could not save the floor plan")
        }
    }

    /** Sketches are drawn to scale, so they need no calibration. */
    suspend fun createFromSketch(name: String, sketch: Sketch): Long {
        val project = Project(
            name = name,
            createdAt = System.currentTimeMillis(),
            planFile = "${UUID.randomUUID()}$SKETCH_SUFFIX",
            planWidthPx = sketch.columns * CELL_PX,
            planHeightPx = sketch.rows * CELL_PX,
            metersPerPixel = CELL_METERS / CELL_PX,
        )
        return create(project) { it.writeText(sketch.encode()) }
    }

    /** Throws [IOException] when the plan can't be read. */
    suspend fun loadPlan(project: Project): FloorPlan = withFile(project) { file ->
        if (project.isSketch) {
            try {
                FloorPlan.Drawing(Sketch.decode(file.readText()))
            } catch (e: IllegalArgumentException) {
                throw IOException("The sketch is broken", e)
            }
        } else {
            FloorPlan.Image(ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)).asImageBitmap())
        }
    }

    suspend fun saveSketch(project: Project, sketch: Sketch) = withFile(project) { file ->
        // Renaming replaces the old sketch in one step, so a crash can't leave half a file
        val draft = File(file.path + ".tmp")
        draft.writeText(sketch.encode())
        if (!draft.renameTo(file)) throw IOException("Could not save the sketch")
    }

    /** Also deletes the survey points and the floor plan. */
    suspend fun delete(project: Project) {
        dao.delete(project)
        if (project.planFile != null) withFile(project) { it.delete() }
    }

    private suspend fun create(project: Project, write: (File) -> Unit): Long = withFile(project) { file ->
        try {
            plansDir.mkdirs()
            write(file)
            dao.insert(project)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    private suspend fun <T> withFile(project: Project, action: suspend (File) -> T): T = fileLock.withLock {
        withContext(Dispatchers.IO) {
            action(File(plansDir, project.planFile ?: throw IOException("The project has no floor plan")))
        }
    }
}
