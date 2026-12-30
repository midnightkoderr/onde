package com.onde.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DistanceTest {
    @Test
    fun `distances are read in meters`() {
        assertEquals(5f, parseDistance("5.0", DistanceUnit.METERS)!!, 1e-4f)
        assertEquals(2.5f, parseDistance(" 2,5 ", DistanceUnit.METERS)!!, 1e-4f)
        assertEquals(4.8768f, parseDistance("16", DistanceUnit.FEET)!!, 1e-4f)
    }

    @Test
    fun `useless input is rejected`() {
        for (text in listOf("", "abc", "0", "-3", "NaN", "Infinity")) {
            assertNull(text, parseDistance(text, DistanceUnit.METERS))
        }
    }
}
