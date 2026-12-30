package com.onde.heatmap

import com.onde.data.Project
import com.onde.data.SurveyPointWithNearby
import kotlin.math.ceil
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Enough for every view mode plus a few access point filters. */
private const val CACHED_FIELDS = 8
private const val DEFAULT_RESOLUTION = 256

/** Influence radius on plans without a scale, as a share of the longer side. */
private const val UNCALIBRATED_RADIUS_SHARE = 0.25f

data class HeatmapSettings(
    val mode: HeatmapMode = HeatmapMode.SIGNAL,
    val ramp: ColorRamp = ColorRamp.CLASSIC,
    /** Limits the heatmap to one access point. Has no effect on roaming zones. */
    val bssid: String? = null,
    /** How far a pin reaches. Only used once the plan's scale is calibrated. */
    val radiusMeters: Float = 5f,
    val power: Float = 2f,
)

data class RoamingZone(val bssid: String, val color: Int)

/** Everything needed to draw a heatmap and its legend. */
class HeatmapLayer(
    val grid: Grid,
    /** ARGB, not premultiplied, row by row. */
    val pixels: IntArray,
    /** Null for roaming zones. */
    val scale: ValueScale?,
    /** Empty in every mode but roaming. */
    val zones: List<RoamingZone>,
    /** Empty in every mode but signal. */
    val contours: List<Contour>,
    /** Share of the plan within reach of a pin. */
    val coveredShare: Float,
    /** Share of the plan measured or estimated below the dead zone level. Null in every mode but signal. */
    val deadZoneShare: Float?,
)

/**
 * Turns survey points into heatmap pixels. Interpolated fields are cached, so changing the colors or
 * going back to an earlier view mode doesn't interpolate again.
 */
class HeatmapEngine(private val resolution: Int = DEFAULT_RESOLUTION) {
    private data class FieldKey(
        val grid: Grid,
        val samples: List<Sample>,
        val isZones: Boolean,
        val radius: Float,
        val power: Float,
    )

    private val mutex = Mutex()
    private val fields = object : LinkedHashMap<FieldKey, Field>(CACHED_FIELDS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<FieldKey, Field>) = size > CACHED_FIELDS
    }

    internal var interpolationCount = 0
        private set

    /** Safe to call from any thread and to cancel when newer data arrives. */
    suspend fun compute(
        project: Project,
        points: List<SurveyPointWithNearby>,
        settings: HeatmapSettings,
    ): HeatmapLayer = withContext(Dispatchers.Default) {
        val grid = Grid.forPlan(project.planWidthPx, project.planHeightPx, resolution)
        val radius = radiusInCells(project, settings.radiusMeters)
        if (settings.mode == HeatmapMode.ROAMING) {
            zoneLayer(grid, points, radius, settings.power)
        } else {
            scalarLayer(grid, points, radius, settings)
        }
    }

    private suspend fun zoneLayer(
        grid: Grid,
        points: List<SurveyPointWithNearby>,
        radius: Float,
        power: Float,
    ): HeatmapLayer {
        // In order of first appearance, so that new pins don't change the existing colors
        val bssids = points.mapNotNull { it.point.connection.bssid }.distinct()
        val samples = points.mapNotNull { (point) ->
            point.connection.bssid?.let { Sample(point.x, point.y, bssids.indexOf(it).toFloat()) }
        }
        val field = field(FieldKey(grid, samples, isZones = true, radius, power)) as ZoneField
        return HeatmapLayer(
            grid = grid,
            pixels = field.paint { zoneColor(field.zones[it]) },
            scale = null,
            zones = bssids.mapIndexed { zone, bssid -> RoamingZone(bssid, zoneColor(zone)) },
            contours = emptyList(),
            coveredShare = field.shareOf { field.zones[it] >= 0 },
            deadZoneShare = null,
        )
    }

    private suspend fun scalarLayer(
        grid: Grid,
        points: List<SurveyPointWithNearby>,
        radius: Float,
        settings: HeatmapSettings,
    ): HeatmapLayer {
        val samples = points.mapNotNull { pin ->
            pin.valueFor(settings.mode, settings.bssid)?.let { Sample(pin.point.x, pin.point.y, it) }
        }
        val field = field(FieldKey(grid, samples, isZones = false, radius, settings.power)) as ScalarField
        val scale = scaleFor(settings.mode, samples)
        return HeatmapLayer(
            grid = grid,
            pixels = field.paint { settings.ramp.colorAt(scale.fraction(field.values[it])) },
            scale = scale,
            zones = emptyList(),
            contours = if (settings.mode == HeatmapMode.SIGNAL) {
                CONTOUR_LEVELS_DBM.map { field.contour(it) }
            } else {
                emptyList()
            },
            coveredShare = field.shareOf { !field.values[it].isNaN() },
            deadZoneShare = if (settings.mode == HeatmapMode.SIGNAL) {
                // Cells without a value are never below the level
                field.shareOf { field.values[it] < CONTOUR_LEVELS_DBM.last() }
            } else {
                null
            },
        )
    }

    private suspend fun field(key: FieldKey): Field = mutex.withLock {
        fields[key] ?: run {
            interpolationCount++
            val weighting = Weighting(key.radius, key.power)
            val field = if (key.isZones) {
                findZones(key.grid, key.samples, weighting)
            } else {
                interpolate(key.grid, key.samples, weighting)
            }
            fields[key] = field
            field
        }
    }

    private fun radiusInCells(project: Project, radiusMeters: Float): Float {
        val metersPerPixel = project.metersPerPixel ?: return resolution * UNCALIBRATED_RADIUS_SHARE
        val cellsPerPixel = resolution / max(project.planWidthPx, project.planHeightPx).toFloat()
        // A pin always covers at least its own cell
        return (radiusMeters / metersPerPixel * cellsPerPixel).coerceAtLeast(1f)
    }
}

private fun scaleFor(mode: HeatmapMode, samples: List<Sample>): ValueScale = when (mode) {
    HeatmapMode.SIGNAL -> ValueScale.SIGNAL_DBM
    HeatmapMode.INTERFERENCE -> ValueScale.INTERFERENCE
    // Link speeds differ too much between devices for a fixed scale: use the next full 100 Mbps
    else -> ValueScale(worst = 0f, best = ceil((samples.maxOfOrNull { it.value } ?: 1f) / 100f) * 100f)
}

private inline fun Field.shareOf(isCounted: (cell: Int) -> Boolean): Float =
    (0 until grid.size).count(isCounted) / grid.size.toFloat()

/** Colors every covered cell. The rest stays transparent. */
private inline fun Field.paint(colorOf: (cell: Int) -> Int): IntArray {
    val pixels = IntArray(grid.size)
    for (cell in pixels.indices) {
        if (coverage[cell] > 0f) pixels[cell] = withCoverage(colorOf(cell), coverage[cell])
    }
    return pixels
}
