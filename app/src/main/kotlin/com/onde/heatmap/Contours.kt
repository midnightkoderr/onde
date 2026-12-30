package com.onde.heatmap

/** Boundaries drawn over the signal heatmap. The last one marks dead zones. */
val CONTOUR_LEVELS_DBM = listOf(-50f, -65f, -75f)

/**
 * The line where the field crosses [level]. [segments] holds `x1, y1, x2, y2` for each piece, from 0
 * to 1 across the floor plan.
 */
class Contour(val level: Float, val segments: FloatArray)

/** Marching squares over the cell centers. Squares touching a cell without a value are skipped. */
internal fun ScalarField.contour(level: Float): Contour {
    val segments = ArrayList<Float>()
    // Crossings of the current square, in the order top, right, bottom, left
    val points = FloatArray(8)
    var count = 0

    fun cross(x1: Int, y1: Int, a: Float, x2: Int, y2: Int, b: Float) {
        if ((a >= level) == (b >= level)) return
        val share = (level - a) / (b - a)
        points[count++] = (x1 + (x2 - x1) * share + 0.5f) / grid.width
        points[count++] = (y1 + (y2 - y1) * share + 0.5f) / grid.height
    }

    fun join(from: Int, to: Int) {
        segments += points[from * 2]
        segments += points[from * 2 + 1]
        segments += points[to * 2]
        segments += points[to * 2 + 1]
    }

    for (y in 0 until grid.height - 1) {
        for (x in 0 until grid.width - 1) {
            val cell = y * grid.width + x
            val topLeft = values[cell]
            val topRight = values[cell + 1]
            val bottomLeft = values[cell + grid.width]
            val bottomRight = values[cell + grid.width + 1]
            val mean = (topLeft + topRight + bottomLeft + bottomRight) / 4
            if (mean.isNaN()) continue

            count = 0
            cross(x, y, topLeft, x + 1, y, topRight)
            cross(x + 1, y, topRight, x + 1, y + 1, bottomRight)
            cross(x, y + 1, bottomLeft, x + 1, y + 1, bottomRight)
            cross(x, y, topLeft, x, y + 1, bottomLeft)
            when (count / 2) {
                2 -> join(0, 1)
                // Opposite corners match: the middle decides which pair is connected
                4 -> if ((mean >= level) == (topLeft >= level)) {
                    join(0, 1)
                    join(2, 3)
                } else {
                    join(0, 3)
                    join(1, 2)
                }
            }
        }
    }
    return Contour(level, segments.toFloatArray())
}
