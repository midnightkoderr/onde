package com.onde.ui.canvas

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewportTest {
    private val anyScale = 0.01f..100f

    @Test
    fun `fit centers the plan`() {
        val viewport = Viewport.fit(Size(200f, 100f), Size(420f, 820f), margin = 10f)
        assertEquals(2f, viewport.scale, 1e-4f)
        assertOffset(Offset(210f, 410f), viewport.toScreen(Offset(100f, 50f)))
    }

    @Test
    fun `plan and screen positions convert back`() {
        val viewport = Viewport(scale = 1.7f, rotation = 33f, offset = Offset(40f, -20f))
        assertOffset(Offset(12f, 34f), viewport.toPlan(viewport.toScreen(Offset(12f, 34f))))
    }

    @Test
    fun `rotation is clockwise like on the canvas`() {
        assertOffset(Offset(0f, 1f), Viewport(1f, 90f, Offset.Zero).toScreen(Offset(1f, 0f)))
    }

    @Test
    fun `the point between the fingers follows them`() {
        val before = Viewport(scale = 1.5f, rotation = 20f, offset = Offset(5f, 6f))
        val centroid = Offset(80f, 90f)
        val pan = Offset(7f, -3f)
        val after = before.transformedBy(centroid, pan, zoom = 2f, turn = 45f, scales = anyScale)
        assertOffset(centroid + pan, after.toScreen(before.toPlan(centroid)))
        assertEquals(3f, after.scale, 1e-4f)
        assertEquals(65f, after.rotation, 1e-4f)
    }

    @Test
    fun `the point between the fingers stays put at the zoom limit`() {
        val before = Viewport(scale = 1f, rotation = 0f, offset = Offset.Zero)
        val centroid = Offset(80f, 90f)
        val after = before.transformedBy(centroid, Offset.Zero, zoom = 5f, turn = 0f, scales = 0.5f..2f)
        assertEquals(2f, after.scale, 1e-4f)
        assertOffset(centroid, after.toScreen(before.toPlan(centroid)))
    }

    private fun assertOffset(expected: Offset, actual: Offset) {
        assertEquals(expected.x, actual.x, 0.01f)
        assertEquals(expected.y, actual.y, 0.01f)
    }
}
