package com.kai.shadowray

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.ads.nativead.NativeAd
import com.kai.shadowray.ads.NativeAdCard
import com.kai.shadowray.ui.*
import com.kai.shadowray.viewmodel.MainViewModel

/** 概览页只读取界面状态，连接、选节点和打开设置均由外层处理。 */
@Composable
internal fun HomeScreen(
    state: MainViewModel.UiState,
    onToggle: () -> Unit,
    chooseNode: () -> Unit,
    settings: () -> Unit,
    connectionAd: NativeAd?,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val height = maxHeight
        // 按可用高度缩放电源按钮，限制极端屏幕下的尺寸。
        val diameter = (height * .35f).coerceIn(184.dp, 258.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
            .padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween) {
            Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(ShadowRayIcons.Ray, null, Modifier.size(29.dp), tint = Ice)
                Spacer(Modifier.width(9.dp))
                Text("ShadowRay", Modifier.weight(1f), fontSize = 25.sp, letterSpacing = (-.8).sp,
                    fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Glass(radius = 24) {
                    Row(Modifier.clickable(onClick = settings).padding(horizontal = 13.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(ShadowRayIcons.Tune, null, Modifier.size(17.dp), tint = Ice)
                        Spacer(Modifier.width(6.dp))
                        Text(state.mode, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
            Column(Modifier.padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                PowerOrb(state.connected, state.connected || (!state.locked && state.coreReady),
                    when {
                        state.connected -> "断开"
                        state.vpn.busy -> "请稍候"
                        state.selected == null -> "添加节点"
                        else -> "连接"
                    }, Modifier.width(diameter), onToggle)
                Spacer(Modifier.height(15.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).background(if (state.connected) Mint else Pearl.copy(.72f), CircleShape))
                    Spacer(Modifier.width(9.dp))
                    Text(when {
                        state.connected -> "已连接"
                        state.vpn.busy -> state.vpn.message
                        else -> "未连接"
                    }, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(5.dp))
                // 计时来自 VPN 服务，页面重建时不会从零开始。
                val seconds = state.vpn.seconds
                Text(when {
                    state.connected -> "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
                    state.vpn.busy -> "正在更新隧道状态"
                    state.message == "准备就绪" -> "轻点电源按钮连接"
                    else -> state.message
                }, color = if (state.connected) Mint else Pearl, fontSize = 15.sp,
                    letterSpacing = if (state.connected) 2.sp else 0.sp)
            }
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (connectionAd != null) NativeAdCard(connectionAd, Modifier.fillMaxWidth())
                Glass(Modifier.fillMaxWidth()) {
                    Column(Modifier.clickable(onClick = chooseNode).padding(horizontal = 18.dp, vertical = 16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RoundIcon(ShadowRayIcons.Globe, Ice)
                            Spacer(Modifier.width(12.dp))
                            // 名称区域单独处理显隐，卡片剩余部分保留选节点操作。
                            CurrentNodeName(state.selectedNodeName, state.selected?.id, Modifier.weight(1f))
                            Icon(ShadowRayIcons.Next, "选择节点", Modifier.size(19.dp), tint = Pearl)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 13.dp), color = Color.White.copy(.15f))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val selected = state.selected
                            Text(if (selected == null) "扫码或粘贴分享链接" else
                                selected.title + if (selected.ipv4Only) "   ·   IPv4" else "   ·   双栈",
                                Modifier.weight(1f), color = Pearl, fontSize = 13.sp)
                            if (selected != null) {
                                Icon(ShadowRayIcons.Speed, "HTTPS 延迟", Modifier.size(17.dp), tint = Ice)
                                Spacer(Modifier.width(6.dp))
                                Text(selected.latency, fontSize = 13.sp, color = Ice)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Traffic("上传", state.upload, Violet, state.vpn.rates.map { it.first }, true, Modifier.weight(1f))
                    Traffic("下载", state.download, Ice, state.vpn.rates.map { it.second }, false, Modifier.weight(1f))
                }
            }
        }
    }
}

/** 只在概览层遮盖地址，保留原始名称供节点列表和编辑页使用。 */
@Composable
private fun CurrentNodeName(name: String, id: String?, modifier: Modifier) {
    val masked = remember(name) { maskNodeIp(name) }
    // 明文状态只在当前节点和当前页面内有效，不写入可恢复状态。
    var visible by remember(id, name) { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { visible = false }
    // 名称中没有 IP 时不拦截点击，让父卡片处理跳转。
    val toggle = if (masked == name) Modifier else Modifier.clickable(
        onClickLabel = if (visible) "隐藏 IP" else "显示 IP",
        role = androidx.compose.ui.semantics.Role.Button
    ) { visible = !visible }
    Row(modifier.then(toggle).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("当前节点", color = Pearl, fontSize = 12.sp)
            Text(if (visible) name else masked, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                maxLines = if (visible) 3 else 1, overflow = TextOverflow.Ellipsis)
        }
        if (masked != name) {
            Icon(if (visible) ShadowRayIcons.Eye else ShadowRayIcons.EyeOff,
                null, Modifier.padding(horizontal = 12.dp).size(21.dp), tint = Ice)
        }
    }
}

/** 统一圆形图标的底色、描边和尺寸，供各页面复用。 */
@Composable
internal fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Box(Modifier.size(43.dp).background(tint.copy(.15f), CircleShape)
        .border(1.dp,tint.copy(.3f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(23.dp), tint = tint)
    }
}

/** 绘制最近的上传或下载速率，采样点来自同一条服务状态流。 */
@Composable
private fun Traffic(title: String, value: String, tint: Color, samples: List<Long>, upload: Boolean, modifier: Modifier) {
    Glass(modifier, radius = 24) {
        Column(Modifier.fillMaxWidth().padding(top = 15.dp)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(ShadowRayIcons.Arrow, null, Modifier.size(16.dp).rotate(if (upload) 180f else 0f), tint = tint)
                Spacer(Modifier.width(5.dp))
                Text(title, fontSize = 13.sp, color = Pearl)
            }
            Text(value, Modifier.padding(start = 16.dp, end = 8.dp, top = 3.dp), fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Canvas(Modifier.fillMaxWidth().height(34.dp)) {
                // 设置纵轴下限，避免低流量抖动占满整张图。
                val peak = (samples.maxOrNull() ?: 0L).coerceAtLeast(1024L)
                val path = Path()
                for (i in 0..23) {
                    val v = samples.getOrNull(i - (24 - samples.size)) ?: 0L
                    val y = size.height * (.73f - .65f * v / peak)
                    val x = size.width * i / 23
                    if (i == 0) path.moveTo(x,y) else path.lineTo(x,y)
                }
                drawPath(path, tint.copy(.8f), style = Stroke(1.5.dp.toPx(), join = StrokeJoin.Round))
                path.lineTo(size.width, size.height); path.lineTo(0f, size.height); path.close()
                drawPath(path, Brush.verticalGradient(listOf(tint.copy(.44f), tint.copy(.04f))))
            }
        }
    }
}
