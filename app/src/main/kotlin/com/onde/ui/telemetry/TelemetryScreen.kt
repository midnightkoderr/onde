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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.onde.R
import com.onde.ui.common.BackButton
import com.onde.ui.common.SecondaryText
import com.onde.ui.common.radioSummary
import com.onde.wifi.AccessPoint
import com.onde.wifi.WifiConnection
import com.onde.wifi.WifiScan
import com.onde.wifi.WifiTelemetry
import com.onde.wifi.WifiTelemetryRepository
import com.onde.wifi.signalQuality

/** Live readings of the connection and everything in range. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelemetryScreen(repository: WifiTelemetryRepository, onBack: () -> Unit) {
    val telemetry by repository.telemetry.collectAsStateWithLifecycle()
    LifecycleResumeEffect(repository) {
        repository.refreshAccess()
        onPauseOrDispose { }
    }
    var isChannelsOpen by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.projects_live)) },
                navigationIcon = { BackButton(onBack) },
            )
        },
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            PrimaryTabRow(selectedTabIndex = if (isChannelsOpen) 1 else 0) {
                Tab(
                    selected = !isChannelsOpen,
                    onClick = { isChannelsOpen = false },
                    text = { Text(stringResource(R.string.tab_nearby)) },
                )
                Tab(
                    selected = isChannelsOpen,
                    onClick = { isChannelsOpen = true },
                    text = { Text(stringResource(R.string.tab_channels)) },
                )
            }
            if (isChannelsOpen) {
                ChannelsTab(telemetry, repository.bands, onAccessChanged = repository::refreshAccess)
            } else {
                NearbyTab(telemetry, onAccessChanged = repository::refreshAccess)
            }
        }
    }
}

@Composable
private fun NearbyTab(telemetry: WifiTelemetry, onAccessChanged: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { WifiAccessCard(telemetry.access, onAccessChanged) }
        item { ConnectionCard(telemetry.connection) }
        if (telemetry.access.canScan) {
            item { ScanHeader(telemetry.scan) }
            items(telemetry.scan.accessPoints) { AccessPointRow(it) }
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
        ScanNotes(scan)
    }
}

/** Explains why the scan results may be old. */
@Composable
internal fun ScanNotes(scan: WifiScan) {
    if (scan.isThrottled) SecondaryText(stringResource(R.string.scan_throttled))
    if (scan.wasLastRequestRefused) SecondaryText(stringResource(R.string.scan_refused))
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
