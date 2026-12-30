package com.onde.ui.survey

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.onde.data.SurveyPoint
import com.onde.data.SurveyPointWithNearby
import com.onde.heatmap.CONTOUR_LEVELS_DBM
import com.onde.heatmap.ColorRamp
import com.onde.heatmap.Contour
import com.onde.heatmap.ValueScale
import com.onde.plan.FloorPlan
import com.onde.steps.StepGuide
import com.onde.ui.canvas.CanvasGestures
import com.onde.ui.canvas.PlanCanvas
import com.onde.ui.canvas.Viewport
import com.onde.ui.canvas.ViewportState
import com.onde.ui.canvas.drawSketch
import com.onde.ui.canvas.onPlan

private val DeadZoneLine = Color(0xFFFF5252)

/** Two ends of a line in plan pixels. */
data class CalibrationLine(val start: Offset, val end: Offset) {
    val length: Float get() = (end - start).getDistance()
}

/** A pin away from its saved position. */
private data class DraggedPin(val point: SurveyPoint, val position: Offset, val isReleased: Boolean = false)

class SurveyActions(
    /** Positions go from 0 to 1 across the floor plan. */
    val onAdd: (x: Float, y: Float) -> Unit,
    val onMove: (pin: SurveyPoint, x: Float, y: Float) -> Unit,
    val onInspect: (pinId: Long) -> Unit,
)

@Composable
fun SurveyCanvas(
    state: ViewportState,
    plan: FloorPlan?,
    points: List<SurveyPointWithNearby>,
    heatmap: HeatmapImage?,
    display: DisplaySettings,
    guide: State<StepGuide?>,
    accent: Color,
    actions: SurveyActions,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalHapticFeedback.current
    var dragged by remember { mutableStateOf<DraggedPin?>(null) }
    // Held at the new position until the database has it, so that the pin doesn't jump back
    LaunchedEffect(points) {
        if (dragged?.isReleased == true) dragged = null
    }
    val size = state.planSize
    val contours = remember(heatmap, size) {
        heatmap?.contoursOn(size).orEmpty()
    }

    val gestures = object : CanvasGestures {
        override fun onTap(position: Offset, reach: Float) {
            if (position in size) actions.onAdd(position.x / size.width, position.y / size.height)
        }

        override fun startLongPress(position: Offset, reach: Float): Boolean {
            val pin = points.map { it.point }.minByOrNull { (it.on(size) - position).getDistance() }
            if (pin == null || (pin.on(size) - position).getDistance() > reach) return false
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            dragged = DraggedPin(pin, pin.on(size))
            return true
        }

        override fun onDrag(position: Offset) {
            val inside = Offset(position.x.coerceIn(0f, size.width), position.y.coerceIn(0f, size.height))
            dragged = dragged?.copy(position = inside)
        }

        override fun onDragEnd() {
            val pin = dragged ?: return
            if (pin.position == pin.point.on(size)) {
                dragged = null
                actions.onInspect(pin.point.id)
            } else {
                dragged = pin.copy(isReleased = true)
                actions.onMove(pin.point, pin.position.x / size.width, pin.position.y / size.height)
            }
        }

        override fun onDragCancel() {
            dragged = null
        }
    }

    PlanCanvas(state, gestures, modifier) { view ->
        drawSurvey(view, size, plan, heatmap, contours, display)
        for ((point) in points) {
            val moved = dragged?.takeIf { it.point.id == point.id }
            drawPin(
                center = view.toScreen(moved?.position ?: point.on(size)),
                color = pinColor(point, display.heatmap.ramp),
                isLarge = moved != null,
            )
        }
        guide.value?.let { drawGuide(it, view, accent) }
    }
}

/** Lines of one contour level, as pairs of ends in plan pixels. */
internal class PlanContour(val level: Float, val lines: List<Offset>)

internal fun HeatmapImage.contoursOn(plan: Size): List<PlanContour> =
    layer.contours.map { PlanContour(it.level, it.toPlan(plan)) }

/** Draws the floor plan with its heatmap, without pins. [size] is the size of the plan in plan pixels. */
internal fun DrawScope.drawSurvey(
    view: Viewport,
    size: Size,
    plan: FloorPlan?,
    heatmap: HeatmapImage?,
    contours: List<PlanContour>,
    display: DisplaySettings,
) = onPlan(view) {
    if (plan is FloorPlan.Image) drawImage(plan.bitmap, dstSize = size.toIntSize())
    if (heatmap != null) {
        drawImage(
            image = heatmap.bitmap,
            dstSize = size.toIntSize(),
            alpha = display.opacity,
            filterQuality = FilterQuality.Low,
        )
    }
    if (plan is FloorPlan.Drawing) drawSketch(plan.sketch)
    if (display.hasContours) contours.forEach { drawContour(it.level, it.lines, view.scale) }
}

/** Lets the user draw a line and adjust its ends. */
@Composable
fun CalibrationCanvas(
    state: ViewportState,
    plan: FloorPlan?,
    line: MutableState<CalibrationLine?>,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    var drawn by line
    val gestures = object : CanvasGestures {
        override fun startDrag(position: Offset, reach: Float): Boolean {
            // The dragged end is always the second one
            val old = drawn
            drawn = when {
                old != null && (old.end - position).getDistance() <= reach -> old
                old != null && (old.start - position).getDistance() <= reach -> CalibrationLine(old.end, old.start)
                else -> CalibrationLine(position, position)
            }
            return true
        }

        override fun startLongPress(position: Offset, reach: Float) = startDrag(position, reach)

        override fun onDrag(position: Offset) {
            drawn = drawn?.copy(end = position)
        }
    }
    PlanCanvas(state, gestures, modifier) { view ->
        onPlan(view) {
            when (plan) {
                is FloorPlan.Image -> drawImage(plan.bitmap, dstSize = state.planSize.toIntSize())
                is FloorPlan.Drawing -> drawSketch(plan.sketch)
                null -> Unit
            }
        }
        drawn?.let {
            val start = view.toScreen(it.start)
            val end = view.toScreen(it.end)
            drawLine(Color.Black, start, end, 6.dp.toPx(), StrokeCap.Round)
            drawLine(accent, start, end, 3.dp.toPx(), StrokeCap.Round)
            for (handle in listOf(start, end)) {
                drawCircle(Color.Black, 12.dp.toPx(), handle, style = Stroke(5.dp.toPx()))
                drawCircle(accent, 12.dp.toPx(), handle, style = Stroke(2.dp.toPx()))
            }
        }
    }
}

private operator fun Size.contains(position: Offset) = position.x in 0f..width && position.y in 0f..height

private fun Size.toIntSize() = IntSize(width.toInt(), height.toInt())

internal fun SurveyPoint.on(plan: Size) = Offset(x * plan.width, y * plan.height)

internal fun pinColor(point: SurveyPoint, ramp: ColorRamp) =
    Color(ramp.colorAt(ValueScale.SIGNAL_DBM.fraction(point.connection.rssiDbm.toFloat())))

/** Pairs of line ends in plan pixels. */
private fun Contour.toPlan(plan: Size): List<Offset> =
    List(segments.size / 2) { Offset(segments[it * 2] * plan.width, segments[it * 2 + 1] * plan.height) }

private fun DrawScope.drawContour(level: Float, lines: List<Offset>, scale: Float) {
    val color = if (level == CONTOUR_LEVELS_DBM.last()) DeadZoneLine else Color.White
    drawPoints(lines, PointMode.Lines, Color.Black, 3.dp.toPx() / scale, StrokeCap.Round)
    drawPoints(lines, PointMode.Lines, color, 1.5.dp.toPx() / scale, StrokeCap.Round)
}

internal fun DrawScope.drawPin(center: Offset, color: Color, isLarge: Boolean) {
    val radius = (if (isLarge) 14.dp else 7.dp).toPx()
    drawCircle(Color.Black, radius + 3.dp.toPx(), center)
    drawCircle(Color.White, radius + 1.5.dp.toPx(), center)
    drawCircle(color, radius, center)
}

/** An arrow at the estimated position that points where the phone points. */
private fun DrawScope.drawGuide(guide: StepGuide, view: Viewport, color: Color) {
    val center = view.toScreen(guide.position)
    val tip = view.toScreen(guide.position + guide.direction) - center
    val forward = tip / tip.getDistance() * 14.dp.toPx()
    val side = Offset(-forward.y, forward.x) * 0.7f
    val arrow = Path().apply {
        moveTo(center + forward)
        lineTo(center - forward * 0.8f + side)
        lineTo(center - forward * 0.4f)
        lineTo(center - forward * 0.8f - side)
        close()
    }
    drawPath(arrow, Color.Black, style = Stroke(4.dp.toPx()))
    drawPath(arrow, color)
}

private fun Path.moveTo(point: Offset) = moveTo(point.x, point.y)

private fun Path.lineTo(point: Offset) = lineTo(point.x, point.y)
