package com.onde.steps

import androidx.compose.ui.geometry.Offset
import kotlin.math.cos
import kotlin.math.sin

/** Shorter walks say too little about the direction and the step length. */
private const val MIN_STEPS = 4f

/** Weight that earlier walks keep with each new one, so a bad compass reading fades out. */
private const val MEMORY = 0.6f

/** Where the user probably is, in plan pixels. [direction] is a unit vector on the plan. */
data class StepGuide(val position: Offset, val direction: Offset)

/**
 * Follows the user between two taps. The plan's orientation and the step length are both unknown at
 * first. Comparing each walk with the distance between its taps gives the rotation and scale that
 * turn steps into plan pixels.
 */
class DeadReckoning {
    private var lastTap: Offset? = null

    /** Sum of the steps since the last tap. One step has length 1, x points east and y south. */
    private var walk = Offset.Zero

    // Least squares fit over the walks. Read as a complex number, fit / fitWeight rotates and scales.
    private var fit = Offset.Zero
    private var fitWeight = 0f

    private val stepToPlan: Offset? get() = if (fitWeight > 0f) fit / fitWeight else null

    /** The user marked their [position] on the plan. */
    fun onTap(position: Offset) {
        val from = lastTap
        if (from != null && from != position && walk.getDistance() >= MIN_STEPS) {
            fit = fit * MEMORY + (position - from).times(walk.conjugate())
            fitWeight = fitWeight * MEMORY + walk.getDistanceSquared()
        }
        lastTap = position
        walk = Offset.Zero
    }

    /** [azimuth] is the heading in radians, clockwise from north. */
    fun onStep(azimuth: Float) {
        walk += heading(azimuth)
    }

    /** Call when steps may have been missed. The alignment stays, the position needs a new tap. */
    fun loseTrack() {
        lastTap = null
        walk = Offset.Zero
    }

    /** Null until the first tap after a start, and until one walk between two taps is known. */
    fun guide(azimuth: Float): StepGuide? {
        val from = lastTap ?: return null
        val stepToPlan = stepToPlan ?: return null
        val direction = stepToPlan.times(heading(azimuth))
        val length = direction.getDistance()
        if (length == 0f) return null
        return StepGuide(position = from + stepToPlan.times(walk), direction = direction / length)
    }
}

private fun heading(azimuth: Float) = Offset(sin(azimuth), -cos(azimuth))

/** Complex product. */
private fun Offset.times(other: Offset) = Offset(x * other.x - y * other.y, x * other.y + y * other.x)

private fun Offset.conjugate() = Offset(x, -y)
