package com.onde.ui.projects

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onde.R
import com.onde.data.Project
import com.onde.data.ProjectRepository
import com.onde.plan.PlanDocument
import com.onde.plan.PlanImporter
import com.onde.plan.Sketch
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreatedProject(val id: Long, val isSketch: Boolean)

data class ProjectsState(
    val isBusy: Boolean = false,
    /** Waiting for a name and page. */
    val document: PlanDocument? = null,
    /** To be opened once. */
    val created: CreatedProject? = null,
    @StringRes val message: Int? = null,
)

class ProjectsViewModel(
    private val repository: ProjectRepository,
    private val importer: PlanImporter,
) : ViewModel() {
    /** Null until loaded. */
    val projects = repository.observeSummaries().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val mutableState = MutableStateFlow(ProjectsState())
    val state: StateFlow<ProjectsState> = mutableState.asStateFlow()

    fun openDocument(uri: Uri) = work(R.string.import_failed) {
        val document = importer.open(uri)
        mutableState.update { it.copy(document = document) }
    }

    fun discardDocument() {
        mutableState.value.document?.let(importer::discard)
        mutableState.update { it.copy(document = null) }
    }

    /** [page] counts from 0. */
    fun importDocument(name: String, page: Int) {
        val document = mutableState.value.document ?: return
        mutableState.update { it.copy(document = null) }
        work(R.string.import_failed) {
            try {
                val id = repository.createFromImage(name, importer.render(document, page))
                mutableState.update { it.copy(created = CreatedProject(id, isSketch = false)) }
            } finally {
                importer.discard(document)
            }
        }
    }

    fun createSketch(name: String, widthMeters: Float, lengthMeters: Float) = work(R.string.save_failed) {
        val id = repository.createFromSketch(name, Sketch.ofSize(widthMeters, lengthMeters))
        mutableState.update { it.copy(created = CreatedProject(id, isSketch = true)) }
    }

    fun rename(project: Project, name: String) {
        viewModelScope.launch { repository.rename(project.id, name) }
    }

    fun delete(project: Project) {
        viewModelScope.launch { repository.delete(project) }
    }

    fun onCreatedOpened() = mutableState.update { it.copy(created = null) }

    fun onMessageShown() = mutableState.update { it.copy(message = null) }

    private fun work(@StringRes failure: Int, action: suspend () -> Unit) {
        viewModelScope.launch {
            mutableState.update { it.copy(isBusy = true) }
            try {
                action()
            } catch (_: IOException) {
                mutableState.update { it.copy(message = failure) }
            } finally {
                mutableState.update { it.copy(isBusy = false) }
            }
        }
    }
}
