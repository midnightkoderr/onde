package com.onde.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Outline = Color(0xFF5C5C5C)
private val OutlineVariant = Color(0xFF333333)

/** Always dark: black surfaces and grey outlines, with dynamic accent colors where supported. */
@Composable
fun OndeTheme(content: @Composable () -> Unit) {
    val accents = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        dynamicDarkColorScheme(LocalContext.current)
    } else {
        darkColorScheme()
    }
    MaterialTheme(
        colorScheme = accents.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF080808),
            surfaceContainer = Color(0xFF0D0D0D),
            surfaceContainerHigh = Color(0xFF121212),
            surfaceContainerHighest = Color(0xFF181818),
            outline = Outline,
            outlineVariant = OutlineVariant,
        ),
        content = content,
    )
}
