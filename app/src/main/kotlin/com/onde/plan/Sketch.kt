package com.onde.plan

import androidx.compose.ui.geometry.Offset
import kotlin.math.ceil

/** Side of one grid square. */
const val CELL_METERS = 0.5f

/** Size of a grid square in plan pixels. Sketches are vectors, so this is only a coordinate scale. */
const val CELL_PX = 32

private const val HEADER = "onde-sketch 1"
private const val MIN_CELLS = 4
private const val MAX_CELLS = 400

/** A crossing of two grid lines. */
data class GridPoint(val x: Int, val y: Int) {
    fun toPlan() = Offset(x * CELL_PX.toFloat(), y * CELL_PX.toFloat())
}

data class Segment(val from: GridPoint, val to: GridPoint)

/** Part of a wall, in grid squares. */
data class WallPiece(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

/** A hand-drawn floor plan on a grid of [columns] by [rows] squares. */
data class Sketch(
    val columns: Int,
    val rows: Int,
    val walls: List<Segment> = emptyList(),
    val doors: List<Segment> = emptyList(),
    val routers: List<GridPoint> = emptyList(),
) {
    /** Closest grid point inside the sketch to a position in plan pixels. */
    fun snap(position: Offset) = GridPoint(
        x = Math.round(position.x / CELL_PX).coerceIn(0, columns),
        y = Math.round(position.y / CELL_PX).coerceIn(0, rows),
    )

    fun withWall(from: GridPoint, to: GridPoint): Sketch =
        if (from == to) this else copy(walls = (walls + Segment(from, to)).distinct())

    fun withDoor(from: GridPoint, to: GridPoint): Sketch =
        if (from == to) this else copy(doors = (doors + Segment(from, to)).distinct())

    fun withRouter(at: GridPoint): Sketch = copy(routers = (routers + at).distinct())

    /** Four walls between two opposite corners. */
    fun withRoom(a: GridPoint, b: GridPoint): Sketch {
        if (a.x == b.x || a.y == b.y) return withWall(a, b)
        val c = GridPoint(b.x, a.y)
        val d = GridPoint(a.x, b.y)
        return withWall(a, c).withWall(c, b).withWall(b, d).withWall(d, a)
    }

    /** Removes the item closest to a position in plan pixels, if one is within [reach]. */
    fun withoutItemAt(position: Offset, reach: Float): Sketch {
        // Walls come last, because doors lie on top of them
        val distances = buildList<Pair<Any, Float>> {
            doors.forEach { add(it to distance(position, it)) }
            routers.forEach { add(it to (position - it.toPlan()).getDistance()) }
            walls.forEach { add(it to distance(position, it)) }
        }
        val (item, distance) = distances.minByOrNull { it.second } ?: return this
        if (distance > reach) return this
        return copy(
            walls = walls.filter { it != item || item in doors },
            doors = doors.filter { it != item },
            routers = routers.filter { it != item },
        )
    }

    /** The walls with openings where doors lie on them. */
    fun solidWalls(): List<WallPiece> = walls.flatMap { wall ->
        val (from, to) = wall
        val dx = to.x - from.x
        val dy = to.y - from.y
        val lengthSquared = (dx * dx + dy * dy).toFloat()
        fun isOnLine(p: GridPoint) = dx * (p.y - from.y) == dy * (p.x - from.x)
        fun shareOf(p: GridPoint) = (dx * (p.x - from.x) + dy * (p.y - from.y)) / lengthSquared

        val openings = doors
            .filter { isOnLine(it.from) && isOnLine(it.to) }
            .map { door -> listOf(shareOf(door.from), shareOf(door.to)).sorted() }
            .sortedBy { it[0] }
        buildList {
            var start = 0f
            fun addUntil(end: Float) {
                if (end > start) {
                    add(WallPiece(from.x + dx * start, from.y + dy * start, from.x + dx * end, from.y + dy * end))
                }
            }
            for ((open, close) in openings) {
                addUntil(open.coerceAtMost(1f))
                start = maxOf(start, close)
            }
            addUntil(1f)
        }
    }

    fun encode(): String = buildString {
        appendLine(HEADER)
        appendLine("size $columns $rows")
        walls.forEach { appendLine("wall ${it.from.x} ${it.from.y} ${it.to.x} ${it.to.y}") }
        doors.forEach { appendLine("door ${it.from.x} ${it.from.y} ${it.to.x} ${it.to.y}") }
        routers.forEach { appendLine("router ${it.x} ${it.y}") }
    }

    companion object {
        /** An empty sketch that is at least as large as the given area. */
        fun ofSize(widthMeters: Float, lengthMeters: Float) =
            Sketch(columns = cellsFor(widthMeters), rows = cellsFor(lengthMeters))

        /** Throws [IllegalArgumentException] when [text] isn't a sketch. */
        fun decode(text: String): Sketch {
            val lines = text.lines().filter { it.isNotBlank() }
            require(lines.size >= 2 && lines[0] == HEADER) { "Not a sketch" }
            val items = lines.drop(1).map { line ->
                val words = line.split(' ')
                words[0] to words.drop(1).map { it.toInt() }
            }
            fun numbers(name: String, count: Int) = items
                .filter { it.first == name }
                .map { (_, numbers) -> numbers.also { require(it.size == count) { "Broken $name" } } }

            fun segments(name: String) =
                numbers(name, 4).map { (x1, y1, x2, y2) -> Segment(GridPoint(x1, y1), GridPoint(x2, y2)) }

            val size = requireNotNull(numbers("size", 2).firstOrNull()) { "The size is missing" }
            return Sketch(
                columns = size[0],
                rows = size[1],
                walls = segments("wall"),
                doors = segments("door"),
                routers = numbers("router", 2).map { (x, y) -> GridPoint(x, y) },
            )
        }

        private fun cellsFor(meters: Float) = ceil(meters / CELL_METERS).toInt().coerceIn(MIN_CELLS, MAX_CELLS)
    }
}

private fun distance(position: Offset, segment: Segment): Float {
    val start = segment.from.toPlan()
    val line = segment.to.toPlan() - start
    val toPosition = position - start
    val share = (toPosition.x * line.x + toPosition.y * line.y) / line.getDistanceSquared()
    return (toPosition - line * share.coerceIn(0f, 1f)).getDistance()
}
