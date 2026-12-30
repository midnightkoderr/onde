package com.onde.heatmap

import org.junit.Assert.assertEquals
import org.junit.Test

class ColorRampTest {
    private fun classic(dbm: Float) = ColorRamp.CLASSIC.colorAt(ValueScale.SIGNAL_DBM.fraction(dbm))

    private fun assertColor(expected: Long, actual: Int) {
        // The color table has 256 steps, so stops in between can be slightly off
        for (shift in listOf(24, 16, 8, 0)) {
            val want = (expected shr shift and 0xFF).toFloat()
            assertEquals("${actual.toUInt().toString(16)}, shift $shift", want, (actual ushr shift and 0xFF).toFloat(), 3f)
        }
    }

    @Test
    fun `classic colors sit at their signal levels`() {
        assertColor(0xFF43A047, classic(-30f))
        assertColor(0xFF43A047, classic(-55f))
        assertColor(0xFFFDD835, classic(-65f))
        assertColor(0xFFF57C00, classic(-75f))
        assertColor(0xFFD32F2F, classic(-85f))
    }

    @Test
    fun `values beyond the scale use its ends`() {
        assertEquals(classic(-85f), classic(-100f))
        assertEquals(classic(-30f), classic(-10f))
    }

    @Test
    fun `every ramp hits its ends`() {
        assertColor(0xFF440154, ColorRamp.VIRIDIS.colorAt(0f))
        assertColor(0xFFFDE725, ColorRamp.VIRIDIS.colorAt(1f))
        assertColor(0xFF000004, ColorRamp.INFERNO.colorAt(0f))
        assertColor(0xFFFCFFA4, ColorRamp.INFERNO.colorAt(1f))
    }

    @Test
    fun `less interference is better`() {
        assertEquals(1f, ValueScale.INTERFERENCE.fraction(0f), 0f)
        assertEquals(0f, ValueScale.INTERFERENCE.fraction(100f), 0f)
    }

    @Test
    fun `coverage only changes the alpha`() {
        assertEquals(0x80112233.toInt(), withCoverage(0xFF112233.toInt(), 0.5f))
        assertEquals(0x00112233, withCoverage(0xFF112233.toInt(), 0f))
    }
}
