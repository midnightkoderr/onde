package com.onde.ui.canvas

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** Two fingers rarely stay parallel while zooming, so small turns are ignored. */
private const val ROTATION_SLOP_DEGREES = 10f

private val REACH = 24.dp

/**
 * What one finger does on a plan. Positions are in plan pixels. `reach` is how far from an item a
 * finger still counts as touching it. Two fingers always move the plan, and so does one finger when
 * no drag starts.
 */
interface CanvasGestures {
    fun onTap(position: Offset, reach: Float) = Unit

    /** Return true to receive the drag. */
    fun startDrag(position: Offset, reach: Float): Boolean = false

    /** Return true to receive the drag that may follow, which ends with [onDragEnd] in any case. */
    fun startLongPress(position: Offset, reach: Float): Boolean = false

    fun onDrag(position: Offset) = Unit

    fun onDragEnd() = Unit

    /** A second finger came down. */
    fun onDragCancel() = Unit
}

private enum class Start { TAP, MOVE, LONG_PRESS, SECOND_FINGER }

internal suspend fun PointerInputScope.detectCanvasGestures(state: ViewportState, gestures: () -> CanvasGestures) =
    awaitEachGesture {
        val down = awaitFirstDown()
        val viewport = state.viewport ?: return@awaitEachGesture
        val position = viewport.toPlan(down.position)
        val reach = REACH.toPx() / viewport.scale
        val start = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitStart(down) }
            ?: Start.LONG_PRESS
        when (start) {
            Start.TAP -> gestures().onTap(position, reach)
            Start.SECOND_FINGER -> transform(state)
            Start.MOVE ->
                if (gestures().startDrag(position, reach)) {
                    drag(state, down, gestures, slop = 0f)
                } else {
                    transform(state)
                }
            Start.LONG_PRESS ->
                if (gestures().startLongPress(position, reach)) {
                    drag(state, down, gestures, slop = viewConfiguration.touchSlop)
                } else {
                    transform(state)
                }
        }
    }

private suspend fun AwaitPointerEventScope.awaitStart(down: PointerInputChange): Start {
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1) return Start.SECOND_FINGER
        val change = event.changes.find { it.id == down.id }
        if (change == null || !change.pressed) return Start.TAP
        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) return Start.MOVE
    }
}

private suspend fun AwaitPointerEventScope.drag(
    state: ViewportState,
    down: PointerInputChange,
    gestures: () -> CanvasGestures,
    slop: Float,
) {
    var hasMoved = false
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.count { it.pressed } > 1) {
            gestures().onDragCancel()
            transform(state)
            return
        }
        val change = event.changes.find { it.id == down.id }
        if (change != null) {
            hasMoved = hasMoved || (change.position - down.position).getDistance() > slop
            val viewport = state.viewport
            if (hasMoved && viewport != null) gestures().onDrag(viewport.toPlan(change.position))
            change.consume()
        }
        if (change == null || !change.pressed) {
            gestures().onDragEnd()
            return
        }
    }
}

private suspend fun AwaitPointerEventScope.transform(state: ViewportState) {
    var turned = 0f
    while (true) {
        val event = awaitPointerEvent()
        if (event.changes.none { it.pressed }) return
        val centroid = event.calculateCentroid(useCurrent = false)
        if (centroid != Offset.Unspecified) {
            val turn = event.calculateRotation()
            val wasTurning = abs(turned) > ROTATION_SLOP_DEGREES
            if (!wasTurning) turned += turn
            state.transform(centroid, event.calculatePan(), event.calculateZoom(), if (wasTurning) turn else 0f)
        }
        event.changes.forEach { it.consume() }
    }
}
