package com.kai.shadowray.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** 图标共享线宽和圆角端点，路径坐标统一使用 24 × 24 画布。 */
internal object ShadowRayIcons {
    val Eye = outline("Eye") {
        moveTo(2f,12f)
        curveTo(7f,3f,17f,3f,22f,12f)
        curveTo(17f,21f,7f,21f,2f,12f)
        moveTo(12f,9f)
        curveTo(16f,9f,16f,15f,12f,15f)
        curveTo(8f,15f,8f,9f,12f,9f)
    }
    // 断开的轮廓为斜线留白，缩小后仍可区分显示和隐藏。
    val EyeOff = outline("EyeOff") {
        moveTo(3f,3f); lineTo(21f,21f)
        moveTo(6f,8f); curveTo(4f,9f,3f,10f,2f,12f)
        curveTo(5f,17f,10f,20f,16f,18f)
        moveTo(9f,6f); curveTo(14f,4f,19f,7f,22f,12f)
        lineTo(19f,16f)
        moveTo(10f,10f); curveTo(7f,13f,11f,17f,14f,14f)
    }
    val Globe = outline("Globe") {
        moveTo(12f, 2f)
        curveTo(25.3f,2f,25.3f,22f,12f,22f)
        curveTo(-1.3f,22f,-1.3f,2f,12f,2f)
        curveTo(6f,6f,6f,18f,12f,22f)
        curveTo(18f,18f,18f,6f,12f,2f)
        moveTo(2f,12f); horizontalLineTo(22f)
    }
    val Scan = outline("Scan") {
        moveTo(3f,9f); verticalLineTo(4f); horizontalLineTo(8f)
        moveTo(16f,4f); horizontalLineTo(21f); verticalLineTo(9f)
        moveTo(3f,15f); verticalLineTo(20f); horizontalLineTo(8f)
        moveTo(16f,20f); horizontalLineTo(21f); verticalLineTo(15f)
        moveTo(4f,12f); horizontalLineTo(20f)
    }
    val Image = outline("Image") {
        moveTo(3f,4f); horizontalLineTo(21f);verticalLineTo(20f);horizontalLineTo(3f);close()
        moveTo(3f,17f);lineTo(9f,11f);lineTo(15f,17f)
        moveTo(13f,15f);lineTo(17f,11f);lineTo(21f,15f)
        moveTo(14f,8f);horizontalLineTo(15f)
    }
    val Arrow = outline("Arrow") {
        moveTo(12f,3f);verticalLineTo(21f)
        moveTo(5f,14f);lineTo(12f,21f);lineTo(19f,14f)
    }
    val Next = outline("Next") {
        moveTo(9f,5f);lineTo(16f,12f);lineTo(9f,19f)
    }
    val Ray = outline("Ray") {
        moveTo(2f,11f);lineTo(22f,2f);lineTo(14f,22f);lineTo(10f,14f);close()
        moveTo(10f,14f);lineTo(22f,2f)
    }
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

    val Clipboard = outline("Clipboard") {
        moveTo(8f, 5f); horizontalLineTo(5f); verticalLineTo(21f)
        horizontalLineTo(19f); verticalLineTo(5f); horizontalLineTo(16f)
        moveTo(8f, 3f); horizontalLineTo(16f); verticalLineTo(7f); horizontalLineTo(8f); close()
        moveTo(9f, 12f); horizontalLineTo(15f)
        moveTo(9f, 16f); horizontalLineTo(13f)
    }

    val Download = outline("Download") {
        moveTo(12f, 4f); verticalLineTo(15f)
        moveTo(8f, 11f); lineTo(12f, 15f); lineTo(16f, 11f)
        moveTo(4f, 16f); verticalLineTo(20f)
        horizontalLineTo(20f); verticalLineTo(16f)
    }

    /** 此处只定义轮廓，具体颜色由页面根据交互状态指定。 */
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
