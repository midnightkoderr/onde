package com.onde.wifi

import com.onde.heatmap.AP_A
import com.onde.heatmap.AP_B
import com.onde.heatmap.accessPoint
import com.onde.heatmap.connection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChannelsTest {
    @Test
    fun `an empty band gives its first choice`() {
        val best = WifiBand.entries.associateWith { bestChannel(it, emptyList()) }
        assertEquals(listOf(1, 36, 5), best.values.map { it.option.channel })
        assertTrue(best.values.all { it.crowding == 0f && !it.isSharedWithRadar })
    }

    @Test
    fun `the weakest neighbor wins when every channel is taken`() {
        val others = listOf(
            accessPoint("02:00:00:00:00:01", rssi = -50, frequency = 2412),
            accessPoint("02:00:00:00:00:02", rssi = -80, frequency = 2437),
            accessPoint("02:00:00:00:00:03", rssi = -60, frequency = 2462),
        )
        val best = bestChannel(WifiBand.GHZ_2_4, others)
        assertEquals(6, best.option.channel)
        assertEquals(40f, best.crowding, 0.01f)
    }

    @Test
    fun `channels between two options count for both`() {
        // Channel 3 covers half of channel 1 and a quarter of channel 6
        val others = listOf(accessPoint(AP_B, rssi = -50, frequency = 2422))
        assertEquals(50f, crowding(2412, 20, others), 0.01f)
        assertEquals(25f, crowding(2437, 20, others), 0.01f)
        assertEquals(11, bestChannel(WifiBand.GHZ_2_4, others).option.channel)
    }

    @Test
    fun `radar channels are only suggested when the others are taken`() {
        val low = accessPoint(AP_A, frequency = 5180, center = 5210, width = 80)
        val high = accessPoint(AP_B, frequency = 5745, center = 5775, width = 80)
        val onlyLow = bestChannel(WifiBand.GHZ_5, listOf(low))
        assertEquals(149, onlyLow.option.channel)
        assertFalse(onlyLow.isSharedWithRadar)
        val both = bestChannel(WifiBand.GHZ_5, listOf(low, high))
        assertEquals(52, both.option.channel)
        assertTrue(both.isSharedWithRadar)
    }

    @Test
    fun `the own radio is left out with its guest network`() {
        val own = accessPoint(AP_A)
        val guest = accessPoint(AP_A.dropLast(1) + "2")
        val neighbor = accessPoint(AP_B)
        val all = listOf(own, guest, neighbor)
        assertEquals(listOf(neighbor), all.withoutRadioOf(connection(AP_A)))
        assertEquals(all, all.withoutRadioOf(connection(bssid = null)))
        assertEquals(all, all.withoutRadioOf(null))
    }
}
