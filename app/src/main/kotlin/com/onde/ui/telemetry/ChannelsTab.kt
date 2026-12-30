package com.onde.ui.telemetry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onde.R
import com.onde.ui.common.SecondaryText
import com.onde.wifi.ChannelRating
import com.onde.wifi.WifiBand
import com.onde.wifi.WifiTelemetry
import com.onde.wifi.bestChannel
import com.onde.wifi.withoutRadioOf

/** Channel graph and channel suggestion for one band at a time. */
@Composable
fun ChannelsTab(telemetry: WifiTelemetry, bands: List<WifiBand>, onAccessChanged: () -> Unit) {
    // Follows the connection until the user picks a band
    var picked by rememberSaveable { mutableStateOf<WifiBand?>(null) }
    val connection = telemetry.connection
    val band = picked
        ?: connection?.let { WifiBand.of(it.frequencyMhz) }?.takeIf { it in bands }
        ?: bands.first()
    val accessPoints = telemetry.scan.accessPoints
    val inBand = remember(accessPoints, band) { accessPoints.filter { WifiBand.of(it.frequencyMhz) == band } }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WifiAccessCard(telemetry.access, onAccessChanged)
        if (!telemetry.access.canScan) return@Column
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in bands) {
                FilterChip(selected = option == band, onClick = { picked = option }, label = { Text(option.label) })
            }
        }
        ChannelGraph(band, inBand, connection?.bssid)
        // Without any result there was no scan yet, so an empty band says nothing
        if (accessPoints.isNotEmpty()) {
            BestChannelCard(bestChannel(band, inBand.withoutRadioOf(connection)))
        }
        ScanNotes(telemetry.scan)
    }
}

@Composable
private fun BestChannelCard(rating: ChannelRating) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.channels_best))
            Text(
                stringResource(R.string.radio_channel, rating.option.channel),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.primary,
            )
            SecondaryText(stringResource(R.string.channels_crowding, rating.crowding, rating.option.widthMhz))
            if (rating.isSharedWithRadar) SecondaryText(stringResource(R.string.channels_radar))
        }
    }
}
