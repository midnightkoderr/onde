package com.onde.steps

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

private const val NORTH = 0f
private const val EAST = (PI / 2).toFloat()

class DeadReckoningTest {
    private val reckoning = DeadReckoning()

    @Test
    fun `one walk aligns the plan`() {
        // Walking north moves right on this plan, 10 pixels a step
        reckoning.onTap(Offset(100f, 100f))
        walk(NORTH, 10)
        assertNull(reckoning.guide(NORTH))
        reckoning.onTap(Offset(200f, 100f))

        // So east points down
        walk(EAST, 5)
        val guide = reckoning.guide(EAST)!!
        assertOffset(Offset(200f, 150f), guide.position)
        assertOffset(Offset(0f, 1f), guide.direction)
    }

    @Test
    fun `short walks don't count`() {
        reckoning.onTap(Offset(100f, 100f))
        walk(NORTH, 2)
        reckoning.onTap(Offset(200f, 100f))
        assertNull(reckoning.guide(NORTH))
    }

    @Test
    fun `losing track keeps the alignment`() {
        reckoning.onTap(Offset.Zero)
        walk(NORTH, 10)
        reckoning.onTap(Offset(100f, 0f))
        reckoning.loseTrack()
        assertNull(reckoning.guide(NORTH))
        reckoning.onTap(Offset(50f, 50f))
        assertNotNull(reckoning.guide(NORTH))
    }

    private fun walk(azimuth: Float, steps: Int) = repeat(steps) { reckoning.onStep(azimuth) }

    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.01f)
        assertEquals(expected.y, actual.y, 0.01f)
    }
}
