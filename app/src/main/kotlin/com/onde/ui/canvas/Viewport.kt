package com.onde.ui.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Zoom limits relative to the size at which the whole plan fits the screen. */
private const val MIN_ZOOM = 0.5f
private const val MAX_ZOOM = 20f

/** Maps plan pixels to the screen: scale, then turn by [rotation] degrees, then shift by [offset]. */
data class Viewport(val scale: Float, val rotation: Float, val offset: Offset) {
    fun toScreen(plan: Offset): Offset = (plan * scale).rotatedBy(rotation) + offset

    fun toPlan(screen: Offset): Offset = (screen - offset).rotatedBy(-rotation) / scale

    /** The plan point under [centroid] follows the fingers. */
    fun transformedBy(
        centroid: Offset,
        pan: Offset,
        zoom: Float,
        turn: Float,
        scales: ClosedFloatingPointRange<Float>,
    ): Viewport {
        val anchor = toPlan(centroid)
        val turned = Viewport((scale * zoom).coerceIn(scales), rotation + turn, Offset.Zero)
        return turned.copy(offset = centroid + pan - turned.toScreen(anchor))
    }

    companion object {
        /** Centers the whole plan with [margin] around it. */
        fun fit(plan: Size, screen: Size, margin: Float): Viewport {
            val scale = min(
                (screen.width - 2 * margin) / plan.width,
                (screen.height - 2 * margin) / plan.height,
            ).coerceAtLeast(1e-3f)
            val shift = Offset(screen.width - plan.width * scale, screen.height - plan.height * scale) / 2f
            return Viewport(scale, 0f, shift)
        }
    }
}

private fun Offset.rotatedBy(degrees: Float): Offset {
    val radians = Math.toRadians(degrees.toDouble()).toFloat()
    return Offset(x * cos(radians) - y * sin(radians), x * sin(radians) + y * cos(radians))
}

/** Read [viewport] only while drawing or in event handlers: then moving the plan needs no recomposition. */
class ViewportState(val planSize: Size) {
    /** Null until the canvas has a size. */
    var viewport by mutableStateOf<Viewport?>(null)
        private set

    private var fitted: Viewport? = null

    fun onCanvasSize(size: Size, margin: Float) {
        if (size.isEmpty()) return
        val isFirst = fitted == null
        fitted = Viewport.fit(planSize, size, margin)
        if (isFirst) reset()
    }

    fun reset() {
        viewport = fitted
    }

    fun transform(centroid: Offset, pan: Offset, zoom: Float, turn: Float) {
        val fitScale = fitted?.scale ?: return
        viewport = viewport?.transformedBy(centroid, pan, zoom, turn, fitScale * MIN_ZOOM..fitScale * MAX_ZOOM)
    }
}
