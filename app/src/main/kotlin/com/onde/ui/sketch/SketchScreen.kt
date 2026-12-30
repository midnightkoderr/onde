package com.onde.ui.sketch

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onde.R
import com.onde.plan.CELL_METERS
import com.onde.plan.CELL_PX
import com.onde.plan.GridPoint
import com.onde.plan.Sketch
import com.onde.ui.canvas.CanvasGestures
import com.onde.ui.canvas.PlanCanvas
import com.onde.ui.canvas.ViewportState
import com.onde.ui.canvas.drawSketch
import com.onde.ui.canvas.onPlan
import com.onde.ui.common.ActionIcon
import com.onde.ui.common.BackButton
import com.onde.ui.common.SecondaryText
import kotlin.math.abs
import kotlin.math.hypot

private val HalfMeterLine = Color(0xFF1A1A1A)
private val MeterLine = Color(0xFF333333)

private enum class SketchTool(@StringRes val label: Int, @StringRes val hint: Int) {
    ROOM(R.string.sketch_room, R.string.sketch_drag_hint),
    WALL(R.string.sketch_wall, R.string.sketch_drag_hint),
    DOOR(R.string.sketch_door, R.string.sketch_drag_hint),
    ROUTER(R.string.sketch_router, R.string.sketch_router_hint),
    ERASE(R.string.sketch_erase, R.string.sketch_erase_hint),
}

/** The room, wall or door under the finger. */
private data class Stroke(val tool: SketchTool, val from: GridPoint, val to: GridPoint) {
    fun addTo(sketch: Sketch): Sketch = when (tool) {
        SketchTool.ROOM -> sketch.withRoom(from, to)
        SketchTool.WALL -> sketch.withWall(from, to)
        SketchTool.DOOR -> sketch.withDoor(from, to)
        SketchTool.ROUTER, SketchTool.ERASE -> sketch
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SketchScreen(viewModel: SketchViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tool by rememberSaveable { mutableStateOf(SketchTool.ROOM) }
    var stroke by remember { mutableStateOf<Stroke?>(null) }
    val snackbars = remember { SnackbarHostState() }

    val message = state.message?.let { stringResource(it) }
    LaunchedEffect(message) {
        if (message != null) {
            snackbars.showSnackbar(message)
            viewModel.onMessageShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.survey_edit_sketch)) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    ActionIcon(
                        icon = R.drawable.ic_undo,
                        label = R.string.action_undo,
                        onClick = viewModel::undo,
                        enabled = state.history.isNotEmpty(),
                    )
                    TextButton(onClick = onBack) { Text(stringResource(R.string.action_done)) }
                },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().padding(vertical = 8.dp)) {
                SecondaryText(
                    text = stroke?.let { strokeSize(it) } ?: stringResource(tool.hint),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (entry in SketchTool.entries) {
                        FilterChip(
                            selected = entry == tool,
                            onClick = { tool = entry },
                            label = { Text(stringResource(entry.label)) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { insets ->
        val sketch = state.sketch ?: return@Scaffold
        val viewport = remember(sketch.columns, sketch.rows) {
            ViewportState(Size(sketch.columns * CELL_PX.toFloat(), sketch.rows * CELL_PX.toFloat()))
        }
        val gestures = object : CanvasGestures {
            override fun onTap(position: Offset, reach: Float) {
                when (tool) {
                    SketchTool.ROUTER -> viewModel.edit { it.withRouter(it.snap(position)) }
                    SketchTool.ERASE -> viewModel.edit { it.withoutItemAt(position, reach) }
                    else -> Unit
                }
            }

            override fun startDrag(position: Offset, reach: Float): Boolean {
                if (tool == SketchTool.ROUTER || tool == SketchTool.ERASE) return false
                val start = sketch.snap(position)
                stroke = Stroke(tool, start, start)
                return true
            }

            override fun startLongPress(position: Offset, reach: Float) = startDrag(position, reach)

            override fun onDrag(position: Offset) {
                stroke = stroke?.copy(to = sketch.snap(position))
            }

            override fun onDragEnd() {
                stroke?.let { viewModel.edit(it::addTo) }
                stroke = null
            }

            override fun onDragCancel() {
                stroke = null
            }
        }
        val accent = MaterialTheme.colorScheme.primary
        PlanCanvas(viewport, gestures, Modifier.fillMaxSize().padding(insets)) { view ->
            onPlan(view) {
                drawGrid(sketch, lineWidth = 1.dp.toPx() / view.scale)
                val current = stroke
                drawSketch(current?.addTo(sketch) ?: sketch)
                if (current != null) {
                    drawCircle(accent, radius = 6.dp.toPx() / view.scale, center = current.from.toPlan())
                    drawCircle(accent, radius = 6.dp.toPx() / view.scale, center = current.to.toPlan())
                }
            }
        }
    }
}

private fun DrawScope.drawGrid(sketch: Sketch, lineWidth: Float) {
    val width = sketch.columns * CELL_PX.toFloat()
    val height = sketch.rows * CELL_PX.toFloat()
    // Half meters first, so that the brighter lines stay whole where they cross
    for ((color, isMeter) in listOf(HalfMeterLine to false, MeterLine to true)) {
        for (column in 0..sketch.columns) {
            if ((column % 2 == 0) != isMeter) continue
            val x = column * CELL_PX.toFloat()
            drawLine(color, Offset(x, 0f), Offset(x, height), lineWidth)
        }
        for (row in 0..sketch.rows) {
            if ((row % 2 == 0) != isMeter) continue
            val y = row * CELL_PX.toFloat()
            drawLine(color, Offset(0f, y), Offset(width, y), lineWidth)
        }
    }
}

@Composable
private fun strokeSize(stroke: Stroke): String {
    val width = abs(stroke.to.x - stroke.from.x) * CELL_METERS
    val length = abs(stroke.to.y - stroke.from.y) * CELL_METERS
    return if (stroke.tool == SketchTool.ROOM) {
        stringResource(R.string.sketch_room_size, width, length)
    } else {
        stringResource(R.string.sketch_length, hypot(width, length))
    }
}
