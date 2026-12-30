package com.onde.heatmap

import com.onde.data.Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignalDropTest {
    /** 10 by 10 meters. */
    private val project = Project(
        name = "Home",
        createdAt = 0,
        planFile = null,
        planWidthPx = 1000,
        planHeightPx = 1000,
        metersPerPixel = 0.01f,
    )
    private val pins = listOf(
        surveyPin(0f, 0f, connection(rssi = -40)),
        surveyPin(0.5f, 0f, connection(rssi = -50)),
        surveyPin(0f, 1f, connection(rssi = -60)),
    )

    @Test
    fun `drop is the loss per meter`() {
        assertEquals(2f, signalDropPerMeter(project, pins, bssid = null)!!, 1e-3f)
    }

    @Test
    fun `pins on other access points are left out`() {
        val other = surveyPin(1f, 1f, connection(bssid = AP_B, rssi = -30))
        assertEquals(2f, signalDropPerMeter(project, pins + other, bssid = null)!!, 1e-3f)
        assertNull(signalDropPerMeter(project, pins + other, bssid = AP_B))
    }

    @Test
    fun `needs a scale`() {
        assertNull(signalDropPerMeter(project.copy(metersPerPixel = null), pins, bssid = null))
    }
}
