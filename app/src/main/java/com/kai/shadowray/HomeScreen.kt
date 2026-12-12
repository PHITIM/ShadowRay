package com.kai.shadowray

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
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
                            Column(Modifier.weight(1f)) {
                                Text("当前节点", color = Pearl, fontSize = 12.sp)
                                Text(state.selectedNodeName, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(ShadowRayIcons.Next, "选择节点", Modifier.size(19.dp), tint = Pearl)
                        }
                        HorizontalDivider(Modifier.padding(vertical = 13.dp), color = Color.White.copy(.15f))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            val selected = state.selected
                            Text(if (selected == null) "扫码或粘贴分享链接" else
                                selected.protocol.uppercase() + if (selected.ipv4Only) "   ·   IPv4" else "   ·   双栈",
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

@Composable
internal fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Box(Modifier.size(43.dp).background(tint.copy(.15f), CircleShape)
        .border(1.dp,tint.copy(.3f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(23.dp), tint = tint)
    }
}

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
