package com.onde.wifi

import kotlin.math.max
import kotlin.math.min

/** 5 GHz channels that routers must leave when they detect radar. */
private val RADAR_CHANNELS = 52..144

/** A channel to set on a router, together with the whole range it uses at [widthMhz]. */
data class ChannelOption(val channel: Int, val centerFrequencyMhz: Int, val widthMhz: Int)

/** [crowding] goes from 0 (free) to 100. */
data class ChannelRating(val option: ChannelOption, val crowding: Float, val isSharedWithRadar: Boolean)

/** Ordered by preference, for channels that are equally crowded. */
private val WifiBand.options: List<ChannelOption>
    get() = when (this) {
        // The only channels that don't overlap each other
        WifiBand.GHZ_2_4 -> listOf(1, 6, 11).map { ChannelOption(it, frequencyOf(it), 20) }
        // Blocks of 80 MHz, which routers use by default. The ones without radar come first.
        WifiBand.GHZ_5 -> listOf(36, 149, 52, 100, 116, 132).map { ChannelOption(it, frequencyOf(it) + 30, 80) }
        // The preferred scanning channels, in the lower part that is open in every region with 6 GHz
        WifiBand.GHZ_6 -> (5..85 step 16).map { ChannelOption(it, frequencyOf(it) + 10, 80) }
    }

/** The least crowded channel for a router. Leave out its own radio, see [withoutRadioOf]. */
fun bestChannel(band: WifiBand, others: List<AccessPoint>): ChannelRating = band.options
    .map {
        ChannelRating(
            option = it,
            crowding = crowding(it.centerFrequencyMhz, it.widthMhz, others),
            isSharedWithRadar = band == WifiBand.GHZ_5 && it.channel in RADAR_CHANNELS,
        )
    }
    .minBy { it.crowding }

/**
 * From 0 (free) to 100 (crowded). Each access point takes a share of the channel that grows with its
 * signal and with how much of the channel it overlaps.
 */
fun crowding(centerFrequencyMhz: Int, widthMhz: Int, others: List<AccessPoint>): Float {
    var free = 1f
    for (other in others) {
        val overlap = overlapMhz(centerFrequencyMhz, widthMhz, other.centerFrequencyMhz, other.channelWidthMhz)
        free *= 1 - overlap / widthMhz * signalQuality(other.rssiDbm) / 100f
    }
    return 100 * (1 - free)
}

/**
 * Drops the access point of the [connection] and the other networks from its radio, such as a guest
 * one. Their BSSIDs usually differ only in the first or last byte, and they don't compete with each
 * other. Changes nothing when the BSSID is unknown.
 */
fun List<AccessPoint>.withoutRadioOf(connection: WifiConnection?): List<AccessPoint> {
    val bssid = connection?.bssid ?: return this
    return filterNot {
        it.bssid == bssid ||
            (it.frequencyMhz == connection.frequencyMhz && it.bssid.middleBytes() == bssid.middleBytes())
    }
}

private fun overlapMhz(centerA: Int, widthA: Int, centerB: Int, widthB: Int): Float {
    val low = max(centerA - widthA / 2f, centerB - widthB / 2f)
    val high = min(centerA + widthA / 2f, centerB + widthB / 2f)
    return max(high - low, 0f)
}

private fun String.middleBytes() = substringAfter(':').substringBeforeLast(':')
