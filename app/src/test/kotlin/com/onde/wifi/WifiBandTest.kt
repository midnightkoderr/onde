package com.onde.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiBandTest {
    @Test
    fun `channels follow the band numbering`() {
        val expected = mapOf(
            2412 to 1, 2437 to 6, 2472 to 13, 2484 to 14,
            5180 to 36, 5500 to 100, 5825 to 165, 5885 to 177,
            5935 to 2, 5955 to 1, 6115 to 33, 7115 to 233,
        )
        expected.forEach { (frequency, channel) -> assertEquals("$frequency MHz", channel, channelOf(frequency)) }
    }

    @Test
    fun `frequencies lead back to their channel`() {
        for (frequency in listOf(2412, 2472, 2484, 5180, 5825, 5935, 5955, 7115)) {
            val band = WifiBand.of(frequency)!!
            assertEquals(frequency, band.frequencyOf(channelOf(frequency)!!))
        }
    }

    @Test
    fun `bands split at their edges`() {
        assertEquals(WifiBand.GHZ_2_4, WifiBand.of(2484))
        assertEquals(WifiBand.GHZ_5, WifiBand.of(5885))
        assertEquals(WifiBand.GHZ_6, WifiBand.of(5935))
        assertNull(WifiBand.of(-1))
        assertNull(channelOf(60480))
    }

    @Test
    fun `signal quality is clamped`() {
        assertEquals(100, signalQuality(-30))
        assertEquals(60, signalQuality(-70))
        assertEquals(0, signalQuality(-110))
    }
}
