package com.onde.heatmap

import com.onde.data.Project
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatmapEngineTest {
    private val engine = HeatmapEngine(resolution = 20)
    private val project = Project(
        name = "Home",
        createdAt = 0,
        planFile = null,
        planWidthPx = 2000,
        planHeightPx = 1000,
        metersPerPixel = 0.01f, // 20 m x 10 m, so one cell is 1 m
    )
    private val pins = listOf(
        surveyPin(0.125f, 0.25f, connection(AP_A, rssi = -40, tx = 850)),
        surveyPin(0.875f, 0.25f, connection(AP_B, rssi = -80, tx = 120)),
    )

    private fun compute(settings: HeatmapSettings, project: Project = this.project) =
        runBlocking { engine.compute(project, pins, settings) }

    private fun HeatmapLayer.alphaAt(column: Int, row: Int) = pixels[row * grid.width + column] ushr 24

    @Test
    fun `heatmap covers the calibrated radius`() {
        // The first pin sits on the center of cell (2, 2)
        val layer = compute(HeatmapSettings(radiusMeters = 4f))
        assertEquals(Grid(20, 10), layer.grid)
        assertEquals(255, layer.alphaAt(2, 2))
        assertEquals(255, layer.alphaAt(5, 2))
        assertEquals(0, layer.alphaAt(6, 2))
        assertEquals(255, compute(HeatmapSettings(radiusMeters = 8f)).alphaAt(6, 2))
    }

    @Test
    fun `plans without a scale use a share of their size`() {
        val layer = compute(HeatmapSettings(radiusMeters = 100f), project.copy(metersPerPixel = null))
        assertTrue(layer.alphaAt(6, 2) > 0)
        assertEquals(0, layer.alphaAt(7, 2))
    }

    @Test
    fun `new colors and earlier modes reuse the interpolation`() {
        val classic = compute(HeatmapSettings())
        val viridis = compute(HeatmapSettings(ramp = ColorRamp.VIRIDIS))
        assertEquals(1, engine.interpolationCount)
        assertNotEquals(classic.pixels.toList(), viridis.pixels.toList())

        compute(HeatmapSettings(mode = HeatmapMode.ROAMING))
        assertEquals(2, engine.interpolationCount)
        assertArrayEquals(classic.pixels, compute(HeatmapSettings()).pixels)
        assertEquals(2, engine.interpolationCount)
    }

    @Test
    fun `moving a pin interpolates again`() {
        compute(HeatmapSettings())
        val moved = pins.first().let { it.copy(point = it.point.copy(x = 0.5f)) }
        runBlocking { engine.compute(project, listOf(moved, pins.last()), HeatmapSettings()) }
        assertEquals(2, engine.interpolationCount)
    }

    @Test
    fun `roaming zones come with their legend`() {
        val layer = compute(HeatmapSettings(mode = HeatmapMode.ROAMING))
        assertEquals(listOf(AP_A, AP_B), layer.zones.map { it.bssid })
        assertEquals(layer.zones[0].color, layer.pixels[2 * 20 + 2])
        assertEquals(layer.zones[1].color, layer.pixels[2 * 20 + 17])
        assertNull(layer.scale)
        assertTrue(layer.contours.isEmpty())
    }

    @Test
    fun `contours only exist for the signal`() {
        val layer = compute(HeatmapSettings(radiusMeters = 20f))
        assertEquals(CONTOUR_LEVELS_DBM, layer.contours.map { it.level })
        assertTrue(layer.contours.all { it.segments.isNotEmpty() })
        assertTrue(compute(HeatmapSettings(mode = HeatmapMode.LINK_SPEED)).contours.isEmpty())
    }

    @Test
    fun `link speed scale ends at the next full hundred`() {
        val layer = compute(HeatmapSettings(mode = HeatmapMode.LINK_SPEED))
        assertEquals(ValueScale(0f, 900f), layer.scale)
    }

    @Test
    fun `missing data gives a transparent layer`() {
        val layer = compute(HeatmapSettings(mode = HeatmapMode.INTERFERENCE))
        assertTrue(layer.pixels.all { it == 0 })
    }

    @Test
    fun `shares count covered and dead cells`() {
        // Each pin keeps its own value, because the other one is out of range
        val layer = compute(HeatmapSettings(radiusMeters = 1f))
        assertEquals(2 / 200f, layer.coveredShare, 1e-6f)
        assertEquals(1 / 200f, layer.deadZoneShare!!, 1e-6f)
        assertNull(compute(HeatmapSettings(mode = HeatmapMode.ROAMING)).deadZoneShare)
    }
}
