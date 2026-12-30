package com.onde.ui.sketch

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.onde.R
import com.onde.data.Project
import com.onde.data.ProjectRepository
import com.onde.plan.FloorPlan
import com.onde.plan.Sketch
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SketchState(
    /** Null until loaded. */
    val sketch: Sketch? = null,
    val history: List<Sketch> = emptyList(),
    @StringRes val message: Int? = null,
)

/** Saves after every change. */
class SketchViewModel(projectId: Long, private val repository: ProjectRepository) : ViewModel() {
    private lateinit var project: Project

    private val mutableState = MutableStateFlow(SketchState())
    val state: StateFlow<SketchState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            project = repository.observe(projectId).filterNotNull().first()
            try {
                val plan = repository.loadPlan(project) as? FloorPlan.Drawing
                mutableState.update { it.copy(sketch = plan?.sketch) }
            } catch (_: IOException) {
                mutableState.update { it.copy(message = R.string.survey_plan_failed) }
            }
        }
    }

    fun edit(change: (Sketch) -> Sketch) {
        val before = state.value.sketch ?: return
        val after = change(before)
        if (after == before) return
        mutableState.update { it.copy(sketch = after, history = it.history + before) }
        save(after)
    }

    fun undo() {
        val previous = state.value.history.lastOrNull() ?: return
        mutableState.update { it.copy(sketch = previous, history = it.history.dropLast(1)) }
        save(previous)
    }

    fun onMessageShown() = mutableState.update { it.copy(message = null) }

    private fun save(sketch: Sketch) {
        viewModelScope.launch {
            try {
                repository.saveSketch(project, sketch)
            } catch (_: IOException) {
                mutableState.update { it.copy(message = R.string.save_failed) }
            }
        }
    }
}
