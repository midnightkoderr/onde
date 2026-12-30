package com.onde.heatmap

import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Closest distance in cells that counts, so that a cell right under a pin takes the pin's value. */
private const val MIN_DISTANCE = 1e-3f

/** Share of the influence radius over which the heatmap fades out at its outer edge. */
private const val FADE_SHARE = 0.25f

/** The cells a heatmap is calculated on. They are roughly square on the floor plan. */
data class Grid(val width: Int, val height: Int) {
    val size: Int get() = width * height

    companion object {
        /** [resolution] is the number of cells along the longer side of the plan. */
        fun forPlan(planWidthPx: Int, planHeightPx: Int, resolution: Int): Grid {
            require(planWidthPx > 0 && planHeightPx > 0) { "The floor plan is empty" }
            val longest = max(planWidthPx, planHeightPx).toFloat()
            return Grid(
                width = (resolution * planWidthPx / longest).roundToInt().coerceAtLeast(1),
                height = (resolution * planHeightPx / longest).roundToInt().coerceAtLeast(1),
            )
        }
    }
}

/** A measured value. [x] and [y] go from 0 to 1 across the floor plan. */
data class Sample(val x: Float, val y: Float, val value: Float)

/** Arrays are row by row. [coverage] is 0 where no pin is in range and 1 well inside the range. */
sealed interface Field {
    val grid: Grid
    val coverage: FloatArray
}

/** [values] is NaN where no pin is in range. */
class ScalarField(override val grid: Grid, val values: FloatArray, override val coverage: FloatArray) : Field

/** [zones] holds the winning zone of each cell, or -1 where no pin is in range. */
class ZoneField(override val grid: Grid, val zones: IntArray, override val coverage: FloatArray) : Field

/**
 * Inverse distance weighting, limited to pins within [radius] cells. The weight `((R - d) / d)^power`
 * reaches zero at the radius, so the edge of a pin's range leaves no visible step.
 */
internal class Weighting(private val radius: Float, private val power: Float) {
    init {
        require(radius > 0 && power > 0) { "Radius and power must be positive" }
    }

    private val radiusSquared = radius * radius

    fun isInRange(distanceSquared: Float) = distanceSquared < radiusSquared

    fun weight(distanceSquared: Float): Float {
        val distance = max(sqrt(distanceSquared), MIN_DISTANCE)
        val base = max((radius - distance) / distance, 0f)
        return if (power == 2f) base * base else base.pow(power)
    }

    fun coverage(nearestSquared: Float): Float =
        ((radius - sqrt(nearestSquared)) / (radius * FADE_SHARE)).coerceIn(0f, 1f)
}

/** Weighted average of the samples around each cell. */
internal suspend fun interpolate(grid: Grid, samples: List<Sample>, weighting: Weighting): ScalarField {
    val values = FloatArray(grid.size) { Float.NaN }
    val coverage = FloatArray(grid.size)
    forEachCell(grid, samples, weighting) { cell, distances, nearest ->
        var weightSum = 0f
        var valueSum = 0f
        for (i in distances.indices) {
            if (!weighting.isInRange(distances[i])) continue
            val weight = weighting.weight(distances[i])
            weightSum += weight
            valueSum += weight * samples[i].value
        }
        if (weightSum > 0f) {
            values[cell] = valueSum / weightSum
            coverage[cell] = weighting.coverage(nearest)
        }
    }
    return ScalarField(grid, values, coverage)
}

/** Gives each cell to the zone with the most weight. Sample values are zone numbers from 0. */
internal suspend fun findZones(grid: Grid, samples: List<Sample>, weighting: Weighting): ZoneField {
    val zones = IntArray(grid.size) { -1 }
    val coverage = FloatArray(grid.size)
    val zoneOf = IntArray(samples.size) { samples[it].value.toInt() }
    val votes = FloatArray((zoneOf.maxOrNull() ?: -1) + 1)
    forEachCell(grid, samples, weighting) { cell, distances, nearest ->
        votes.fill(0f)
        for (i in distances.indices) {
            if (weighting.isInRange(distances[i])) votes[zoneOf[i]] += weighting.weight(distances[i])
        }
        var winner = -1
        var most = 0f
        for (zone in votes.indices) {
            if (votes[zone] > most) {
                most = votes[zone]
                winner = zone
            }
        }
        if (winner >= 0) {
            zones[cell] = winner
            coverage[cell] = weighting.coverage(nearest)
        }
    }
    return ZoneField(grid, zones, coverage)
}

/**
 * Calls [action] for every cell with a pin in range, with the squared distances to all pins and to
 * the nearest one, in cells. Stops between rows when the coroutine is cancelled.
 */
private suspend inline fun forEachCell(
    grid: Grid,
    samples: List<Sample>,
    weighting: Weighting,
    action: (cell: Int, distances: FloatArray, nearest: Float) -> Unit,
) {
    val context = currentCoroutineContext()
    // Cell centers sit at half steps
    val pinX = FloatArray(samples.size) { samples[it].x * grid.width - 0.5f }
    val pinY = FloatArray(samples.size) { samples[it].y * grid.height - 0.5f }
    val distances = FloatArray(samples.size)
    for (row in 0 until grid.height) {
        context.ensureActive()
        for (column in 0 until grid.width) {
            var nearest = Float.MAX_VALUE
            for (i in distances.indices) {
                val dx = pinX[i] - column
                val dy = pinY[i] - row
                val distance = dx * dx + dy * dy
                distances[i] = distance
                if (distance < nearest) nearest = distance
            }
            if (weighting.isInRange(nearest)) action(row * grid.width + column, distances, nearest)
        }
    }
}
