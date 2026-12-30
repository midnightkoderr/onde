package com.onde.ui.telemetry

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onde.R
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiBand
import com.onde.wifi.WifiConnection
import com.onde.wifi.WifiScan
import com.onde.wifi.WifiStandard
import com.onde.wifi.WifiTelemetryRepository
import com.onde.wifi.channelOf
import com.onde.wifi.signalQuality

/** Raw live readings, for checking the Wi-Fi engine on a real device. */
@Composable
fun TelemetryScreen(repository: WifiTelemetryRepository) {
    val telemetry by repository.telemetry.collectAsStateWithLifecycle()
    LifecycleResumeEffect(repository) {
        repository.refreshAccess()
        onPauseOrDispose { }
    }
    Scaffold { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { WifiAccessCard(telemetry.access, onAccessChanged = repository::refreshAccess) }
            item { ConnectionCard(telemetry.connection) }
            if (telemetry.access.canScan) {
                item { ScanHeader(telemetry.scan) }
                items(telemetry.scan.accessPoints) { AccessPointRow(it) }
            }
        }
    }
}

@Composable
private fun ConnectionCard(connection: WifiConnection?) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (connection == null) {
                Text(stringResource(R.string.connection_none))
                return@Column
            }
            Text(
                stringResource(R.string.connection_signal, connection.rssiDbm, signalQuality(connection.rssiDbm)),
                style = MaterialTheme.typography.headlineMedium,
            )
            Text(connection.ssid ?: stringResource(R.string.network_name_unavailable))
            connection.bssid?.let { SecondaryText(it) }
            SecondaryText(radioSummary(connection.frequencyMhz, connection.channelWidthMhz, connection.standard))
            connection.txMbps?.let { SecondaryText(stringResource(R.string.connection_tx, it)) }
            connection.rxMbps?.let { SecondaryText(stringResource(R.string.connection_rx, it)) }
        }
    }
}

@Composable
private fun ScanHeader(scan: WifiScan) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            stringResource(R.string.scan_title, scan.accessPoints.size),
            style = MaterialTheme.typography.titleMedium,
        )
        if (scan.isThrottled) SecondaryText(stringResource(R.string.scan_throttled))
        if (scan.wasLastRequestRefused) SecondaryText(stringResource(R.string.scan_refused))
    }
}

@Composable
private fun AccessPointRow(accessPoint: AccessPoint) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(accessPoint.ssid ?: stringResource(R.string.network_hidden), Modifier.weight(1f))
            Text(stringResource(R.string.signal_dbm, accessPoint.rssiDbm))
        }
        SecondaryText(accessPoint.bssid)
        SecondaryText(radioSummary(accessPoint.frequencyMhz, accessPoint.channelWidthMhz, accessPoint.standard))
        HorizontalDivider(Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun SecondaryText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun radioSummary(frequencyMhz: Int, widthMhz: Int?, standard: WifiStandard): String = listOfNotNull(
    WifiBand.of(frequencyMhz)?.label,
    channelOf(frequencyMhz)?.let { stringResource(R.string.radio_channel, it) },
    widthMhz?.let { stringResource(R.string.radio_width, it) },
    standard.label(frequencyMhz),
).joinToString(" · ")
