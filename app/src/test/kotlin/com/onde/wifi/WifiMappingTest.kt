package com.onde.wifi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WifiMappingTest {
    private val callback = connection(ssid = "Home", bssid = "aa:aa:aa:aa:aa:aa", rssi = -50)

    @Test
    fun `ssid loses its quotes and placeholder`() {
        assertEquals("Home", cleanSsid("\"Home\""))
        assertEquals("a\"b", cleanSsid("\"a\"b\""))
        assertEquals("c3a9", cleanSsid("c3a9"))
        assertNull(cleanSsid("<unknown ssid>"))
        assertNull(cleanSsid("\"\""))
        assertNull(cleanSsid(null))
    }

    @Test
    fun `polled reading wins after a roam`() {
        val polled = connection(ssid = "Home", bssid = "bb:bb:bb:bb:bb:bb", rssi = -60)
        assertEquals(polled, mergeConnection(polled, callback))
    }

    @Test
    fun `callback fills in a hidden identity but not the signal`() {
        val polled = connection(ssid = null, bssid = null, rssi = -60)
        assertEquals(callback.copy(rssiDbm = -60), mergeConnection(polled, callback))
    }

    @Test
    fun `callback is used when polling has no reading`() {
        assertEquals(callback, mergeConnection(null, callback))
    }

    private fun connection(ssid: String?, bssid: String?, rssi: Int) = WifiConnection(
        ssid = ssid,
        bssid = bssid,
        rssiDbm = rssi,
        frequencyMhz = 5180,
        channelWidthMhz = null,
        standard = WifiStandard.WIFI_6,
        txMbps = 866,
        rxMbps = 866,
    )
}
