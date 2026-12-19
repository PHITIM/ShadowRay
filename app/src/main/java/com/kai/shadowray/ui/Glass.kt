package com.kai.shadowray.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val white = Color.White
private val clear = Color.Transparent

// 用渐变和缓存路径绘制背景，减少旧设备上的离屏模糊开销。
@Composable
internal fun TideBackdrop() {
    Spacer(Modifier.fillMaxSize().drawWithCache {
        val w = size.width
        val h = size.height
        val sky = Brush.verticalGradient(0f to Color(0xFF07172F), .34f to Color(0xFF154681),
            .64f to Color(0xFF122853), 1f to Color(0xFF09132D))
        fun light(x: Float, y: Float, radius: Float, color: Color) = Brush.radialGradient(
            listOf(color, color.copy(alpha = 0f)), Offset(x * w, y * h), radius * size.maxDimension)
        val aurora = listOf(light(.02f, .19f, .38f, Color(0xBF098CBC)),
            light(.99f, .32f, .38f, Color(0xD95767F3)), light(.92f, .74f, .39f, Color(0x996044BA)),
            light(.0f, .86f, .34f, Color(0x9E006D9A)))
        /** 波峰按画布比例定位，不依赖固定像素尺寸。 */
        fun crest(left: Float, a: Float, b: Float, right: Float) = Path().apply {
            moveTo(-.1f*w, left*h)
            cubicTo(.35f*w, a*h, .68f*w, b*h, 1.1f*w, right*h)
            lineTo(1.1f*w, h); lineTo(-.1f*w, h); close()
        }
        val high = crest(.20f,.48f,.51f,.11f)
        val low = crest(.34f,.60f,.22f,.49f)
        val deep = crest(.62f,.31f,.70f,.49f)
        val highFill = Brush.linearGradient(listOf(Color(0x9D3CD9FF),Color(0x16162A82),Color(0xA99DABFF)),
            Offset(0f,h*.3f),Offset(w,h*.4f))
        val lowFill = Brush.verticalGradient(0f to Color(0x9083D9FF),.3f to Color(0xAC15539D),1f to Ink,
            startY = .35f*h, endY = .78f*h)
        val deepFill = Brush.verticalGradient(listOf(Color(0x88112C61),Color(0xD205173A),Color(0x46082E54)),
            startY = .43f*h, endY = .86f*h)
        val rim = Brush.horizontalGradient(listOf(Color(0x89BEFAFF),clear,Color(0x66DDCCFF)))
        val floor = light(.92f,.85f,.36f, Color(0x9A5545C3))
        val glint = light(.02f,.29f,.25f,Color(0x8038E8FF))
        val lowerLight = light(.0f,.78f,.33f,Color(0x76259DD7))
        onDrawBehind {
            drawRect(sky)
            aurora.forEach { drawRect(it) }
            drawPath(high, highFill)
            drawRect(glint)
            drawPath(high, rim, style = Stroke(.9.dp.toPx()))
            drawPath(low, lowFill)
            drawPath(low, rim, style = Stroke(.8.dp.toPx()))
            drawPath(deep, deepFill)
            drawPath(deep, rim, style = Stroke(.7.dp.toPx()))
            drawRect(floor)
            drawRect(lowerLight)
        }
    })
}

/** 页面卡片共用圆角、半透明填充和高光边缘。 */
@Composable
internal fun Glass(
    modifier: Modifier = Modifier, radius: Int = 26, selected: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(radius.dp)
    val edge = remember(selected) {
        Brush.linearGradient(0f to white.copy(.56f), .32f to white.copy(.12f),
            .68f to white.copy(.08f), 1f to if (selected) Ice else white.copy(.34f))
    }
    val tint = remember(selected) {
        Brush.linearGradient(if (selected) listOf(Color(0xB5216096),Color(0xCD143769))
            else listOf(Color(0xBA294873),Color(0xB1122B54),Color(0xA0293A69)))
    }
    Box(modifier.shadow(9.dp, shape, ambientColor = Ink, spotColor = Ink)
        .clip(shape).background(tint).background(Brush.verticalGradient(
            listOf(white.copy(.09f), clear), endY = 82f)).border(1.dp, edge, shape), content = content)
}

/** 导航选中态只改变高光和颜色，保持三个入口的位置稳定。 */
@Composable
internal fun GlassDock(tab: Int, onTab: (Int) -> Unit, modifier: Modifier = Modifier, hasUpdate: Boolean = false) {
    val labels = listOf("概览","节点","设置")
    val icons = listOf(Icons.Outlined.Home, ShadowRayIcons.Globe, Icons.Outlined.Settings)
    Glass(modifier.fillMaxWidth(), radius = 44) {
        Row(Modifier.fillMaxWidth().padding(6.dp).selectableGroup()) {
            labels.forEachIndexed { index, title ->
                val active = index == tab
                val light by animateFloatAsState(if (active) 1f else 0f, tween(250), label = "Tab light")
                Column(Modifier.weight(1f).clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(white.copy(.28f * light), Ice.copy(.13f * light))))
                    .border(1.dp, white.copy(.29f * light), CircleShape)
                    .selectable(active, role = Role.Tab) { onTab(index) }.padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    val color = if (active) white else Pearl.copy(.82f)
                    Box {
                        Icon(icons[index], null, tint = color, modifier = Modifier.size(24.dp))
                        if (index == 2 && hasUpdate) {
                            Box(Modifier.align(Alignment.TopEnd).offset(x = 5.dp)
                                .size(7.dp).background(Mint, CircleShape))
                        }
                    }
                    Text(title, color = color, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/** 按压缩放由触摸状态驱动，连接配色由服务状态驱动。 */
@Composable
internal fun PowerOrb(connected: Boolean, enabled: Boolean, action: String, modifier: Modifier, toggle: () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (down) .935f else 1f, label = "Press")
    val glow by animateColorAsState(if (connected) Mint else Ice, tween(480), label = "Tunnel light")
    val core by animateColorAsState(if (connected) Color(0xFF007F86) else Color(0xFF1657B9), tween(480), label = "Glass tint")
    Box(modifier.graphicsLayer { scaleX = scale; scaleY = scale }.aspectRatio(1f),
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            /** 以控件中心为原点、半径为单位定位高光。 */
            fun point(x: Float, y: Float) = center + Offset(x*r, y*r)
            val edge = Brush.sweepGradient(listOf(white.copy(.35f), glow, white.copy(.25f), white.copy(.93f),
                white.copy(.12f), glow, white.copy(.35f)))
            drawCircle(Brush.radialGradient(listOf(glow.copy(.7f), glow.copy(0f)), radius = r*1.28f), r*1.28f)
            drawCircle(white.copy(.19f), r*.99f, style = Stroke(1.dp.toPx()))
            drawCircle(white.copy(.09f), r*.9f)
            drawCircle(edge, r*.9f, style = Stroke(1.dp.toPx()))
            drawCircle(Brush.radialGradient(listOf(Ink.copy(.12f), Ink.copy(.45f)),radius=r*.82f),r*.817f)
            drawCircle(Brush.radialGradient(0f to core.copy(.42f), .62f to core.copy(.76f),
                .87f to glow.copy(.4f), 1f to white.copy(.64f), center = point(.02f,.015f),radius=r*.755f), r*.75f)
            drawCircle(Brush.linearGradient(listOf(white.copy(.42f),white.copy(.06f),clear,glow.copy(.32f)),
                point(-.44f,-.65f), point(.32f,.64f)), r*.75f)
            drawCircle(edge, r*.75f, style = Stroke(1.8.dp.toPx()))
            drawArc(white.copy(.9f), 216f, 52f, false, point(-.714f,-.714f),
                Size(r*1.428f,r*1.428f), style = Stroke(1.5.dp.toPx(),cap=StrokeCap.Round))
            drawArc(glow, 42f, 66f, false, point(-.719f,-.719f),
                Size(r*1.438f,r*1.438f), style = Stroke(2.dp.toPx(),cap=StrokeCap.Round))
        }
        Column(Modifier.fillMaxSize(.76f).clip(CircleShape)
            .clickable(interactionSource = touch, indication = null, enabled = enabled, role = Role.Button, onClick = toggle),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Canvas(Modifier.fillMaxWidth(.32f).aspectRatio(1f)) {
                val d = size.width
                drawArc(white, -53f, 286f, false, Offset(.10f*d,.14f*d),Size(.8f*d,.8f*d),
                    style = Stroke(.088f*d,cap=StrokeCap.Round))
                drawLine(white, Offset(.5f*d,.05f*d), Offset(.5f*d,.47f*d),.088f*d,StrokeCap.Round)
            }
            Spacer(Modifier.height(9.dp))
            Text(action, fontSize = 15.sp, color = white, fontWeight = FontWeight.SemiBold)
        }
    }
}
