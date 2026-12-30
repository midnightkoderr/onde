package com.onde.heatmap

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InterpolationTest {
    // Cell centers of an 11 x 1 grid sit at (column + 0.5) / 11
    private val grid = Grid(11, 1)

    private fun pin(column: Int, value: Float) = Sample((column + 0.5f) / 11, 0.5f, value)

    private fun values(radius: Float, power: Float, vararg pins: Sample) =
        runBlocking { interpolate(grid, pins.toList(), Weighting(radius, power)) }

    @Test
    fun `grid keeps the shape of the plan`() {
        assertEquals(Grid(256, 128), Grid.forPlan(2000, 1000, 256))
        assertEquals(Grid(128, 256), Grid.forPlan(1000, 2000, 256))
        assertEquals(Grid(256, 1), Grid.forPlan(10_000, 1, 256))
    }

    @Test
    fun `cells under a pin take its value`() {
        val field = values(20f, 2f, pin(0, -40f), pin(10, -80f))
        assertEquals(-40f, field.values[0], 0.01f)
        assertEquals(-80f, field.values[10], 0.01f)
    }

    @Test
    fun `values between two pins fall steadily and meet halfway`() {
        val field = values(20f, 2f, pin(0, -40f), pin(10, -80f))
        assertEquals(-60f, field.values[5], 0.01f)
        for (i in 1..10) assertTrue("cell $i", field.values[i] < field.values[i - 1])
    }

    @Test
    fun `weights follow the distance and the power`() {
        // Radius 10, distances 2 and 4: base weights are 8 / 2 = 4 and 6 / 4 = 1.5
        val pins = arrayOf(pin(0, 0f), pin(6, 100f))
        assertEquals(100 * 2.25f / 18.25f, values(10f, 2f, *pins).values[2], 0.01f)
        assertEquals(100 * 1.5f / 5.5f, values(10f, 1f, *pins).values[2], 0.01f)
    }

    @Test
    fun `cells out of range stay empty and the edge fades`() {
        val field = values(4f, 2f, pin(0, -40f))
        assertEquals(1f, field.coverage[0], 0f)
        assertEquals(1f, field.coverage[3], 0.001f)
        assertEquals(0f, field.coverage[4], 0.001f)
        assertTrue(field.values[5].isNaN())
        assertEquals(0f, field.coverage[5], 0f)
        assertEquals(0.5f, values(8f, 2f, pin(0, -40f)).coverage[7], 0.001f)
    }

    @Test
    fun `pins on the same spot are averaged`() {
        assertEquals(-50f, values(4f, 2f, pin(5, -40f), pin(5, -60f)).values[5], 0.01f)
    }

    @Test
    fun `no pins give an empty field`() {
        assertTrue(values(4f, 2f).values.all { it.isNaN() })
    }

    @Test
    fun `zones split between their pins`() {
        val field = runBlocking { findZones(grid, listOf(pin(1, 0f), pin(9, 1f)), Weighting(5f, 2f)) }
        assertEquals(listOf(0, 0, 0, 0, 0), field.zones.slice(0..4))
        assertEquals(listOf(1, 1, 1, 1, 1), field.zones.slice(6..10))
    }

    @Test
    fun `zones leave uncovered cells empty`() {
        val field = runBlocking { findZones(grid, listOf(pin(0, 0f)), Weighting(2.5f, 2f)) }
        assertEquals(listOf(0, 0, 0, -1, -1), field.zones.slice(0..4))
    }
}
