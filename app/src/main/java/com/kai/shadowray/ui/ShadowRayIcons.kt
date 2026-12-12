package com.kai.shadowray.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal object ShadowRayIcons {
    val Server = outline("Server") {
        moveTo(4f, 5f); horizontalLineTo(20f); verticalLineTo(10f)
        horizontalLineTo(4f); close()
        moveTo(4f, 14f); horizontalLineTo(20f); verticalLineTo(19f)
        horizontalLineTo(4f); close()
        moveTo(7f, 7.5f); horizontalLineTo(8f)
        moveTo(7f, 16.5f); horizontalLineTo(8f)
    }

    val Speed = outline("Speed") {
        moveTo(4f, 18f)
        curveTo(1f, 11f, 6f, 5f, 12f, 5f)
        curveTo(18f, 5f, 23f, 11f, 20f, 18f)
        close()
        moveTo(12f, 14f); lineTo(16f, 10f)
    }

    val Tune = outline("Tune") {
        moveTo(4f, 6f); horizontalLineTo(20f)
        moveTo(9f, 4f); verticalLineTo(8f)
        moveTo(4f, 12f); horizontalLineTo(20f)
        moveTo(15f, 10f); verticalLineTo(14f)
        moveTo(4f, 18f); horizontalLineTo(20f)
        moveTo(10f, 16f); verticalLineTo(20f)
    }

    val Download = outline("Download") {
        moveTo(12f, 4f); verticalLineTo(15f)
        moveTo(8f, 11f); lineTo(12f, 15f); lineTo(16f, 11f)
        moveTo(4f, 16f); verticalLineTo(20f)
        horizontalLineTo(20f); verticalLineTo(16f)
    }

    private fun outline(name: String, draw: PathBuilder.() -> Unit): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.75f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
                pathBuilder = draw,
            )
        }.build()
}
