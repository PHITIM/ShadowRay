package com.kai.shadowray.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF5B940),
    onPrimary = Color(0xFF17130A),
    background = Color(0xFF090B10),
    surface = Color(0xFF11151D),
    onBackground = Color.White,
    onSurface = Color.White,
)

@Composable
fun ShadowRayTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
