package com.onde.plan

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SketchTest {
    private val empty = Sketch(columns = 20, rows = 10)
    private val wall = empty.withWall(GridPoint(0, 0), GridPoint(10, 0))

    @Test
    fun `size covers the whole area`() {
        assertEquals(Sketch(columns = 9, rows = 6), Sketch.ofSize(4.2f, 3f))
    }

    @Test
    fun `snapping stays inside the sketch`() {
        assertEquals(GridPoint(2, 3), empty.snap(Offset(CELL_PX * 2.4f, CELL_PX * 2.6f)))
        assertEquals(GridPoint(0, 10), empty.snap(Offset(-50f, 9999f)))
    }

    @Test
    fun `a room has four walls`() {
        assertEquals(4, empty.withRoom(GridPoint(1, 1), GridPoint(5, 4)).walls.size)
        assertEquals(1, empty.withRoom(GridPoint(1, 1), GridPoint(5, 1)).walls.size)
        assertEquals(empty, empty.withRoom(GridPoint(1, 1), GridPoint(1, 1)))
    }

    @Test
    fun `doors open the wall below them in either direction`() {
        val expected = listOf(WallPiece(0f, 0f, 2f, 0f), WallPiece(4f, 0f, 10f, 0f))
        assertPieces(expected, wall.withDoor(GridPoint(2, 0), GridPoint(4, 0)))
        assertPieces(expected, wall.withDoor(GridPoint(4, 0), GridPoint(2, 0)))
    }

    @Test
    fun `doors past the end of a wall or away from it leave no extra pieces`() {
        assertPieces(listOf(WallPiece(0f, 0f, 8f, 0f)), wall.withDoor(GridPoint(8, 0), GridPoint(12, 0)))
        assertPieces(listOf(WallPiece(0f, 0f, 10f, 0f)), wall.withDoor(GridPoint(12, 0), GridPoint(14, 0)))
        assertPieces(listOf(WallPiece(0f, 0f, 10f, 0f)), wall.withDoor(GridPoint(2, 1), GridPoint(4, 1)))
    }

    @Test
    fun `erasing takes the door before the wall`() {
        val sketch = wall.withDoor(GridPoint(2, 0), GridPoint(4, 0))
        val onDoor = Offset(CELL_PX * 3f, 2f)
        assertEquals(wall, sketch.withoutItemAt(onDoor, reach = 10f))
        assertEquals(empty, wall.withoutItemAt(onDoor, reach = 10f))
        assertEquals(wall, wall.withoutItemAt(Offset(CELL_PX * 3f, 50f), reach = 10f))
    }

    @Test
    fun `text form keeps everything`() {
        val sketch = wall.withDoor(GridPoint(2, 0), GridPoint(4, 0)).withRouter(GridPoint(7, 7))
        assertEquals(sketch, Sketch.decode(sketch.encode()))
        assertEquals(empty, Sketch.decode(empty.encode()))
    }

    @Test
    fun `broken text is rejected`() {
        for (text in listOf("", "something else", "onde-sketch 1\nwall 1 2 3 4", "onde-sketch 1\nsize 4 4\nwall 1 2")) {
            assertThrows(IllegalArgumentException::class.java) { Sketch.decode(text) }
        }
    }

    private fun assertPieces(expected: List<WallPiece>, sketch: Sketch) {
        val actual = sketch.solidWalls()
        assertEquals(expected.size, actual.size)
        expected.zip(actual).forEach { (a, b) ->
            assertEquals(a.x1, b.x1, 1e-4f)
            assertEquals(a.y1, b.y1, 1e-4f)
            assertEquals(a.x2, b.x2, 1e-4f)
            assertEquals(a.y2, b.y2, 1e-4f)
        }
    }
}
