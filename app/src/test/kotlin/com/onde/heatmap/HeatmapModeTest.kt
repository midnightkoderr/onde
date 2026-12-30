package com.onde.heatmap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeatmapModeTest {
    private val own = accessPoint(AP_A)

    @Test
    fun `signal filter also uses access points the phone was not connected to`() {
        val pin = surveyPin(0f, 0f, connection(AP_A, rssi = -50), accessPoint(AP_B, rssi = -72))
        assertEquals(-50f, pin.valueFor(HeatmapMode.SIGNAL, null))
        assertEquals(-50f, pin.valueFor(HeatmapMode.SIGNAL, AP_A))
        assertEquals(-72f, pin.valueFor(HeatmapMode.SIGNAL, AP_B))
        assertNull(pin.valueFor(HeatmapMode.SIGNAL, "02:cc:cc:cc:cc:01"))
    }

    @Test
    fun `link speed belongs to the connected access point`() {
        val pin = surveyPin(0f, 0f, connection(AP_A, tx = 433), accessPoint(AP_B))
        assertEquals(433f, pin.valueFor(HeatmapMode.LINK_SPEED, null))
        assertNull(pin.valueFor(HeatmapMode.LINK_SPEED, AP_B))
        assertNull(surveyPin(0f, 0f, connection(tx = null)).valueFor(HeatmapMode.LINK_SPEED, null))
    }

    @Test
    fun `interference is unknown without a scan or an identity`() {
        assertNull(interferenceScore(connection(), emptyList()))
        assertNull(interferenceScore(connection(bssid = null), listOf(own)))
    }

    @Test
    fun `own access point and its other networks do not interfere`() {
        val guest = accessPoint("06:aa:aa:aa:aa:02")
        assertEquals(0f, interferenceScore(connection(), listOf(own, guest))!!, 0.01f)
    }

    @Test
    fun `interference grows with overlap and signal`() {
        fun score(frequency: Int, rssi: Int) =
            interferenceScore(connection(), listOf(own, accessPoint(AP_B, rssi, frequency)))!!
        assertEquals(100f, score(2412, -50), 0.01f)
        assertEquals(50f, score(2412, -75), 0.01f)
        assertEquals(50f, score(2422, -50), 0.01f)
        assertEquals(0f, score(2437, -50), 0.01f)
    }

    @Test
    fun `wide channels overlap by their full width`() {
        // Channel 36 at 80 MHz covers channel 48, although their primary channels differ
        val wide = accessPoint(AP_A, frequency = 5180, center = 5210, width = 80)
        val other = accessPoint(AP_B, rssi = -50, frequency = 5240)
        assertEquals(25f, interferenceScore(connection(frequency = 5180), listOf(wide, other))!!, 0.01f)
    }

    @Test
    fun `several neighbors add up without passing 100`() {
        val others = listOf(AP_B, "02:cc:cc:cc:cc:01").map { accessPoint(it, rssi = -75) }
        assertEquals(75f, interferenceScore(connection(), others + own)!!, 0.01f)
    }
}
