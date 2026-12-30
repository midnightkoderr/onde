package com.onde.heatmap

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ContoursTest {
    private fun field(width: Int, height: Int, vararg values: Float) =
        ScalarField(Grid(width, height), values, FloatArray(values.size) { 1f })

    @Test
    fun `line sits where the level is crossed`() {
        val segments = field(2, 2, -60f, -70f, -60f, -70f).contour(-65f).segments
        // Halfway between the cell centers at 0.25 and 0.75
        assertArrayEquals(floatArrayOf(0.5f, 0.25f, 0.5f, 0.75f), segments, 0.001f)
    }

    @Test
    fun `line moves with the values`() {
        val segments = field(2, 2, -60f, -80f, -60f, -80f).contour(-65f).segments
        assertArrayEquals(floatArrayOf(0.375f, 0.25f, 0.375f, 0.75f), segments, 0.001f)
    }

    @Test
    fun `flat areas have no line`() {
        assertEquals(0, field(2, 2, -60f, -60f, -60f, -60f).contour(-65f).segments.size)
        assertEquals(0, field(2, 2, -65f, -65f, -65f, -65f).contour(-65f).segments.size)
    }

    @Test
    fun `squares with empty cells are skipped`() {
        assertEquals(0, field(2, 2, -60f, -70f, Float.NaN, -70f).contour(-65f).segments.size)
    }

    @Test
    fun `a peak is surrounded by a closed line`() {
        val segments = field(3, 3, 0f, 0f, 0f, 0f, 10f, 0f, 0f, 0f, 0f).contour(5f).segments
        assertEquals(4 * 4, segments.size)
        // Every corner of the line belongs to exactly two pieces
        val ends = segments.toList().chunked(2).groupingBy { it }.eachCount()
        assertEquals(4, ends.size)
        assertEquals(setOf(2), ends.values.toSet())
    }

    @Test
    fun `saddles connect the corners that match the middle`() {
        // Mean 6 is above 5, so the high corners stay joined and the low ones are cut off
        val joined = field(2, 2, 12f, 0f, 0f, 12f).contour(5f).segments
        assertEquals(8, joined.size)
        // First piece runs from the top edge to the right edge, around the low top right corner
        assertEquals(0.25f, joined[1], 0.001f)
        assertEquals(0.75f, joined[2], 0.001f)

        // Mean 4 is below 5, so the high corners are cut off
        val split = field(2, 2, 8f, 0f, 0f, 8f).contour(5f).segments
        assertEquals(0.25f, split[1], 0.001f)
        assertEquals(0.25f, split[2], 0.001f)
    }
}
