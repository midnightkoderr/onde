package com.onde.wifi

enum class WifiBand(val label: String) {
    GHZ_2_4("2.4 GHz"),
    GHZ_5("5 GHz"),
    GHZ_6("6 GHz"),
    ;

    /** Middle of a 20 MHz [channel] of this band. */
    fun frequencyOf(channel: Int): Int = when (this) {
        GHZ_2_4 -> if (channel == 14) 2484 else 2407 + 5 * channel
        GHZ_5 -> 5000 + 5 * channel
        GHZ_6 -> if (channel == 2) 5935 else 5950 + 5 * channel
    }

    companion object {
        fun of(frequencyMhz: Int): WifiBand? = when (frequencyMhz) {
            in 2400..2500 -> GHZ_2_4
            in 5150..5924 -> GHZ_5
            in 5925..7125 -> GHZ_6
            else -> null
        }
    }
}

/** Channel number for a primary channel frequency, or null outside the known Wi-Fi bands. */
fun channelOf(frequencyMhz: Int): Int? = when (WifiBand.of(frequencyMhz)) {
    WifiBand.GHZ_2_4 -> if (frequencyMhz == 2484) 14 else (frequencyMhz - 2407) / 5
    WifiBand.GHZ_5 -> (frequencyMhz - 5000) / 5
    // Channel 2 is the only 6 GHz channel that doesn't follow the 5950 MHz base
    WifiBand.GHZ_6 -> if (frequencyMhz == 5935) 2 else (frequencyMhz - 5950) / 5
    null -> null
}

/** Signal quality in percent: 0 at -100 dBm or weaker, 100 at -50 dBm or stronger. */
fun signalQuality(rssiDbm: Int): Int = (2 * (rssiDbm + 100)).coerceIn(0, 100)
