package com.onde.ui.telemetry

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.onde.R
import com.onde.wifi.WifiAccess

// Android 12+ ignores a request for precise location that doesn't include approximate location
private val WifiPermissions = buildList {
    add(Manifest.permission.ACCESS_FINE_LOCATION)
    add(Manifest.permission.ACCESS_COARSE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.NEARBY_WIFI_DEVICES)
}.toTypedArray()

/** Asks for whatever is still missing for network names and scans. Shows nothing once all is set. */
@Composable
fun WifiAccessCard(access: WifiAccess, onAccessChanged: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    // Android stops showing the dialog after repeated denials. Then only the settings page is left.
    var isDialogBlocked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        isDialogBlocked = grants[Manifest.permission.ACCESS_FINE_LOCATION] != true &&
            activity?.canAskForLocation() == false
        onAccessChanged()
    }
    when {
        !access.hasFineLocation && isDialogBlocked -> AccessCard(
            message = stringResource(R.string.access_location_blocked),
            action = stringResource(R.string.access_open_settings),
            onAction = { context.openAppSettings() },
            modifier = modifier,
        )
        !access.hasFineLocation -> AccessCard(
            message = stringResource(R.string.access_location_needed),
            action = stringResource(R.string.access_allow),
            onAction = { launcher.launch(WifiPermissions) },
            modifier = modifier,
        )
        !access.isLocationOn -> AccessCard(
            message = stringResource(R.string.access_location_off),
            action = stringResource(R.string.access_turn_on_location),
            onAction = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
            modifier = modifier,
        )
    }
}

@Composable
private fun AccessCard(message: String, action: String, onAction: () -> Unit, modifier: Modifier) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(message)
            OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

private fun Activity.canAskForLocation() =
    shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION)

private fun Context.openAppSettings() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
