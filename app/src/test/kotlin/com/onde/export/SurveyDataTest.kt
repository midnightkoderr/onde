package com.onde.export

import com.onde.data.Project
import com.onde.heatmap.AP_A
import com.onde.heatmap.AP_B
import com.onde.heatmap.accessPoint
import com.onde.heatmap.connection
import com.onde.heatmap.surveyPin
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SurveyDataTest {
    private val project = Project(
        id = 1,
        name = "My \"home\"",
        createdAt = 0,
        planFile = null,
        planWidthPx = 1000,
        planHeightPx = 500,
        metersPerPixel = 0.01f,
    )
    private val pin = surveyPin(0.5f, 0.2f, connection(rssi = -60), accessPoint(AP_A), accessPoint(AP_B))

    private fun rows(project: Project, ssid: String?): List<String> {
        val named = pin.copy(point = pin.point.copy(connection = pin.point.connection.copy(ssid = ssid)))
        return surveyCsv(project, listOf(named)).removeSuffix("\r\n").split("\r\n")
    }

    @Test
    fun `csv has a header and one row per pin`() {
        val (header, row) = rows(project, "Home")
        assertEquals(
            "x,y,x_m,y_m,recorded_at,ssid,bssid,rssi_dbm,quality_percent,frequency_mhz,band,channel," +
                "width_mhz,standard,tx_mbps,rx_mbps,nearby_count",
            header,
        )
        assertEquals("0.5,0.2,5.0,1.0,1970-01-01T00:00:00Z,Home,$AP_A,-60,80,2412,2.4 GHz,1,,Wi-Fi 6,300,,2", row)
    }

    @Test
    fun `csv leaves unknown values empty`() {
        val row = rows(project.copy(metersPerPixel = null), ssid = null)[1]
        assertTrue(row, row.startsWith("0.5,0.2,,,1970-01-01T00:00:00Z,,$AP_A,"))
    }

    @Test
    fun `csv escapes network names`() {
        assertTrue(rows(project, "a,\"b\"")[1].contains(",\"a,\"\"b\"\"\",$AP_A"))
        assertTrue(rows(project, "=1+1")[1].contains(",'=1+1,$AP_A"))
    }

    @Test
    fun `json holds the project, pins and nearby access points`() {
        val json = JSONObject(surveyJson(project, listOf(pin)))
        assertEquals("My \"home\"", json.getJSONObject("project").getString("name"))
        assertEquals(0.01, json.getJSONObject("project").getDouble("meters_per_pixel"), 0.0)

        val saved = json.getJSONArray("pins").getJSONObject(0)
        assertEquals(5.0, saved.getDouble("x_m"), 0.0)
        assertEquals(-60, saved.getJSONObject("connection").getInt("rssi_dbm"))
        assertFalse(saved.getJSONObject("connection").has("rx_mbps"))
        assertEquals(2, saved.getJSONArray("nearby").length())
        assertEquals(AP_B, saved.getJSONArray("nearby").getJSONObject(1).getString("bssid"))
    }
}
