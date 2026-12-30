package com.onde.ui.common

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.onde.R
import com.onde.wifi.WifiBand
import com.onde.wifi.WifiStandard
import com.onde.wifi.channelOf

@Composable
fun SecondaryText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun ActionIcon(
    @DrawableRes icon: Int,
    @StringRes label: Int,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    IconButton(onClick = onClick, enabled = enabled) {
        Icon(painterResource(icon), contentDescription = stringResource(label))
    }
}

@Composable
fun BackButton(onBack: () -> Unit) = ActionIcon(R.drawable.ic_back, R.string.action_back, onBack)

@Composable
fun radioSummary(frequencyMhz: Int, widthMhz: Int?, standard: WifiStandard): String = listOfNotNull(
    WifiBand.of(frequencyMhz)?.label,
    channelOf(frequencyMhz)?.let { stringResource(R.string.radio_channel, it) },
    widthMhz?.let { stringResource(R.string.radio_width, it) },
    standard.label(frequencyMhz),
).joinToString(" · ")
