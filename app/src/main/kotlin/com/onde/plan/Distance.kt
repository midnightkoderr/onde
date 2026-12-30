package com.onde.plan

enum class DistanceUnit(val meters: Float) {
    METERS(1f),
    FEET(0.3048f),
}

/** Reads a typed distance in meters. Accepts a decimal comma. Null unless it is above zero. */
fun parseDistance(text: String, unit: DistanceUnit): Float? =
    text.trim().replace(',', '.').toFloatOrNull()
        ?.let { it * unit.meters }
        ?.takeIf { it.isFinite() && it > 0f }
