package com.onde.heatmap

import kotlin.math.roundToInt

private const val STEPS = 256

/** Maps values to 0 (worst) to 1 (best). [worst] is the larger number when less is better. */
data class ValueScale(val worst: Float, val best: Float) {
    fun fraction(value: Float): Float = ((value - worst) / (best - worst)).coerceIn(0f, 1f)

    companion object {
        val SIGNAL_DBM = ValueScale(worst = -85f, best = -30f)
        val INTERFERENCE = ValueScale(worst = 100f, best = 0f)
    }
}

/** Color scales from worst to best. Colors are opaque ARGB. */
enum class ColorRamp(private vararg val stops: Pair<Float, Long>) {
    /** On the signal scale: red at -85 dBm, orange at -75, yellow at -65, green from -55 up. */
    CLASSIC(
        0f to 0xFFD32F2F,
        10f / 55f to 0xFFF57C00,
        20f / 55f to 0xFFFDD835,
        30f / 55f to 0xFF43A047,
        1f to 0xFF43A047,
    ),
    VIRIDIS(
        0f to 0xFF440154,
        0.125f to 0xFF472D7B,
        0.25f to 0xFF3B528B,
        0.375f to 0xFF2C728E,
        0.5f to 0xFF21918C,
        0.625f to 0xFF28AE80,
        0.75f to 0xFF5EC962,
        0.875f to 0xFFADDC30,
        1f to 0xFFFDE725,
    ),
    INFERNO(
        0f to 0xFF000004,
        0.125f to 0xFF210C4A,
        0.25f to 0xFF57106E,
        0.375f to 0xFF8A226A,
        0.5f to 0xFFBC3754,
        0.625f to 0xFFE45A31,
        0.75f to 0xFFF98E09,
        0.875f to 0xFFF9CB35,
        1f to 0xFFFCFFA4,
    ),
    ;

    private val table by lazy { IntArray(STEPS) { mix(it / (STEPS - 1f)) } }

    /** [fraction] goes from 0 (worst) to 1 (best). */
    fun colorAt(fraction: Float): Int = table[(fraction.coerceIn(0f, 1f) * (STEPS - 1)).roundToInt()]

    private fun mix(fraction: Float): Int {
        val upper = stops.indexOfFirst { it.first >= fraction }.coerceAtLeast(1)
        val (start, from) = stops[upper - 1]
        val (end, to) = stops[upper]
        val share = (fraction - start) / (end - start)
        fun channel(shift: Int): Int {
            val a = (from shr shift and 0xFF).toInt()
            val b = (to shr shift and 0xFF).toInt()
            return (a + (b - a) * share).roundToInt() shl shift
        }
        return (0xFF shl 24) or channel(16) or channel(8) or channel(0)
    }
}

/** Okabe-Ito colors, which stay distinct with color blindness. They repeat after eight zones. */
private val ZONE_COLORS = longArrayOf(
    0xFF56B4E9, 0xFFE69F00, 0xFF009E73, 0xFFCC79A7, 0xFFF0E442, 0xFF0072B2, 0xFFD55E00, 0xFF999999,
)

internal fun zoneColor(zone: Int): Int = ZONE_COLORS[zone % ZONE_COLORS.size].toInt()

/** Scales the alpha of an opaque [color]. */
internal fun withCoverage(color: Int, coverage: Float): Int =
    ((coverage * 255).roundToInt() shl 24) or (color and 0xFFFFFF)
