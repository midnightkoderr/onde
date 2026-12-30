package com.onde.ui.canvas

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.onde.plan.CELL_PX
import com.onde.plan.Segment
import com.onde.plan.Sketch
import kotlin.math.atan2

private val WallColor = Color(0xFFE0E0E0)
private val DoorColor = Color(0xFF9E9E9E)
private const val WALL_WIDTH = 6f
private const val DOOR_WIDTH = 2.5f

/** Pan, zoom and rotate area for a floor plan. [onDraw] draws in screen pixels, see [onPlan]. */
@Composable
fun PlanCanvas(
    state: ViewportState,
    gestures: CanvasGestures,
    modifier: Modifier = Modifier,
    onDraw: DrawScope.(Viewport) -> Unit,
) {
    val currentGestures by rememberUpdatedState(gestures)
    val margin = with(LocalDensity.current) { 24.dp.toPx() }
    Canvas(
        modifier
            .clipToBounds()
            .onSizeChanged { state.onCanvasSize(it.toSize(), margin) }
            .pointerInput(state) { detectCanvasGestures(state) { currentGestures } },
    ) {
        state.viewport?.let { onDraw(it) }
    }
}

/** Draws in plan pixels. */
inline fun DrawScope.onPlan(viewport: Viewport, crossinline draw: DrawScope.() -> Unit) = withTransform({
    translate(viewport.offset.x, viewport.offset.y)
    rotate(viewport.rotation, Offset.Zero)
    scale(viewport.scale, viewport.scale, Offset.Zero)
}) { draw() }

/** Draws walls, doors and routers in plan pixels. */
fun DrawScope.drawSketch(sketch: Sketch) {
    for (wall in sketch.solidWalls()) {
        drawLine(
            color = WallColor,
            start = Offset(wall.x1, wall.y1) * CELL_PX.toFloat(),
            end = Offset(wall.x2, wall.y2) * CELL_PX.toFloat(),
            strokeWidth = WALL_WIDTH,
            cap = StrokeCap.Round,
        )
    }
    sketch.doors.forEach { drawDoor(it) }
    sketch.routers.forEach { drawRouter(it.toPlan()) }
}

/** An open door leaf and the arc it swings along. */
private fun DrawScope.drawDoor(door: Segment) {
    val hinge = door.from.toPlan()
    val opening = door.to.toPlan() - hinge
    val radius = opening.getDistance()
    drawLine(DoorColor, hinge, hinge + Offset(opening.y, -opening.x), DOOR_WIDTH)
    drawArc(
        color = DoorColor,
        startAngle = Math.toDegrees(atan2(opening.y, opening.x).toDouble()).toFloat(),
        sweepAngle = -90f,
        useCenter = false,
        topLeft = hinge - Offset(radius, radius),
        size = Size(radius * 2, radius * 2),
        style = Stroke(DOOR_WIDTH),
    )
}

private fun DrawScope.drawRouter(center: Offset) {
    drawCircle(Color.Black, radius = 22f, center = center)
    drawCircle(WallColor, radius = 22f, center = center, style = Stroke(2f))
    val dot = center + Offset(0f, 9f)
    drawCircle(WallColor, radius = 3f, center = dot)
    for (radius in listOf(10f, 18f)) {
        drawArc(
            color = WallColor,
            startAngle = -135f,
            sweepAngle = 90f,
            useCenter = false,
            topLeft = dot - Offset(radius, radius),
            size = Size(radius * 2, radius * 2),
            style = Stroke(3f, cap = StrokeCap.Round),
        )
    }
}
