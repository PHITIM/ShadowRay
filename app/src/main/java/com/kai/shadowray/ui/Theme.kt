package com.kai.shadowray.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val Ink = Color(0xFF07152B)
internal val Ice = Color(0xFF9AE9FF)
internal val Pearl = Color(0xFFD0E0F7)
internal val Mint = Color(0xFF76F8D4)
internal val Violet = Color(0xFFC7BCFF)

// 深色主题统一指定控件的背景和前景色。
private val colors = darkColorScheme(
    primary = Ice, onPrimary = Ink, secondary = Violet, tertiary = Mint,
    background = Ink, surface = Color(0xFF132544), surfaceContainerHigh = Color(0xFF1A3156),
    surfaceVariant = Color(0xFF334769), onSurfaceVariant = Pearl, outline = Color(0xFF879CC3),
    onBackground = Color.White, onSurface = Color.White, error = Color(0xFFFFB2C1),
)

/** 从应用根节点向各页面提供同一套 Material 主题。 */
@Composable
fun ShadowRayTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = colors,
        shapes = Shapes(small = RoundedCornerShape(15.dp), medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(26.dp), extraLarge = RoundedCornerShape(32.dp)),
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.onBackground, content = content)
    }
}
