package com.kai.shadowray

import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.text.style.TextOverflow
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.android.gms.ads.nativead.NativeAd
import com.kai.shadowray.ads.AdMobController
import com.kai.shadowray.ads.NativeAdCard
import com.kai.shadowray.data.ProxyNode
import com.kai.shadowray.ui.ShadowRayTheme
import com.kai.shadowray.ui.ShadowRayIcons
import com.kai.shadowray.viewmodel.MainViewModel
import com.kai.shadowray.rules.RuleStore
import com.kai.shadowray.rules.RuleUpdater
import androidx.compose.ui.platform.LocalContext
import androidx.work.WorkManager
import androidx.work.WorkInfo

class MainActivity : ComponentActivity() {
    private lateinit var ads: AdMobController

    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) startVpnService()
        else Toast.makeText(this, "未授权 VPN，未启动连接", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RuleUpdater.schedule(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(0xFF11151D.toInt()),
        )
        ads = AdMobController(this)
        ads.start()
        setContent {
            ShadowRayTheme {
                val model: MainViewModel = viewModel()
                val state by model.uiState.collectAsStateWithLifecycle()
                ShadowRayApp(
                    state = state,
                    ads = ads,
                    onToggle = {
                        if (state.connected) stopVpnService() else requestVpnPermission()
                    },
                    onSelectNode = model::selectNode,
                    model = model,
                    onAdPrivacyOptions = {
                        ads.showPrivacyOptions {
                            Toast.makeText(this, R.string.ad_privacy_unavailable, Toast.LENGTH_SHORT).show()
                        }
                    },
                )
            }
        }
    }

    private fun requestVpnPermission() {
        val intent = VpnService.prepare(this)
        if (intent == null) startVpnService() else vpnLauncher.launch(intent)
    }

    private fun startVpnService() {
        val intent = Intent(this, com.kai.shadowray.vpn.ShadowRayVpnService::class.java).apply {
            action = com.kai.shadowray.vpn.ShadowRayVpnService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
        ads.onVpnStartDispatched()
    }

    private fun stopVpnService() {
        startService(Intent(this, com.kai.shadowray.vpn.ShadowRayVpnService::class.java).apply {
            action = com.kai.shadowray.vpn.ShadowRayVpnService.ACTION_STOP
        })
    }
}

private val Bg = Color(0xFF090B10)
private val Surface = Color(0xFF11151D)
private val Surface2 = Color(0xFF181E28)
private val Accent = Color(0xFFF5B940)
private val Muted = Color(0xFF8A94A6)

@Composable
private fun ShadowRayApp(
    state: MainViewModel.UiState,
    ads: AdMobController,
    onToggle: () -> Unit,
    onSelectNode: (String) -> Unit,
    model: MainViewModel,
    onAdPrivacyOptions: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        containerColor = Bg,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar(
                containerColor = Surface,
                windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            ) {
                NavigationBarItem(tab == 0, { tab = 0 }, icon = { Icon(Icons.Outlined.Home, null) }, label = { Text("概览") })
                NavigationBarItem(tab == 1, { tab = 1 }, icon = { Icon(ShadowRayIcons.Server, null) }, label = { Text("节点") })
                NavigationBarItem(tab == 2, { tab = 2 }, icon = { Icon(Icons.Outlined.Settings, null) }, label = { Text("设置") })
            }
        }
    ) { padding ->
        val content = Modifier.padding(padding).consumeWindowInsets(padding)
        when (tab) {
            0 -> {
                DisposableEffect(ads) {
                    ads.setOverviewVisible(true)
                    onDispose { ads.setOverviewVisible(false) }
                }
                HomeScreen(state, { if (state.selected == null) tab = 1 else onToggle() },
                    { tab = 1 }, ads.connectionAd, content)
            }
            1 -> {
                DisposableEffect(ads) {
                    ads.setNodesVisible(true)
                    onDispose { ads.setNodesVisible(false) }
                }
                NodesScreen(state, model, onSelectNode, ads.nodesAd, content)
            }
            else -> SettingsScreen(content, ads.privacyOptionsRequired, onAdPrivacyOptions, state,
                model::setIpv4Only, model::setSplitRouting) { tab = 1 }
        }
    }
}

@Composable
private fun HomeScreen(
    state: MainViewModel.UiState,
    onToggle: () -> Unit,
    chooseNode: () -> Unit,
    connectionAd: NativeAd?,
    modifier: Modifier,
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("ShadowRay", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(state.mode + if (state.selected?.ipv4Only != false) " · IPv4" else " · IPv4 / IPv6",
                    color = Accent, style = MaterialTheme.typography.bodySmall)
            }
            Surface(shape = RoundedCornerShape(50), color = if (state.coreReady) Color(0x2229D17D) else Color(0x22F5B940)) {
                Text(if (state.coreReady) "Xray ${state.version}" else "检查核心", color = if (state.coreReady) Color(0xFF52D98C) else Accent, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), style = MaterialTheme.typography.labelSmall)
            }
        }

        Spacer(Modifier.height(28.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(24.dp)) {
                Text(if (state.connected) "隧道已开启" else if (state.vpn.busy) "处理中" else "未连接", color = Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(state.message, color = Muted, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(24.dp))
                Button(onClick = onToggle, enabled = state.connected || (!state.locked && state.coreReady), shape = CircleShape, colors = ButtonDefaults.buttonColors(containerColor = if (state.connected) Color(0xFFB94A4A) else Accent), modifier = Modifier.size(148.dp)) {
                    Text(if (state.connected) "断开" else if (state.selected == null) "添加节点" else "连接", color = if (state.connected) Color.White else Color(0xFF17130A), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatPill("HTTPS 延迟", state.selected?.latency ?: "—", ShadowRayIcons.Speed)
                    StatPill("协议", state.selected?.protocol?.uppercase() ?: "—", ShadowRayIcons.Server)
                }
            }
        }
        if (connectionAd != null) {
            Spacer(Modifier.height(18.dp))
            NativeAdCard(connectionAd, Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(18.dp))
        Text("当前配置", color = Muted, style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(8.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Surface2), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable(onClick = chooseNode).padding(16.dp)) {
                Box(Modifier.size(42.dp).clip(CircleShape).background(Accent), contentAlignment = Alignment.Center) { Text("SR", color = Bg, fontWeight = FontWeight.Bold) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) { Text(state.selectedNodeName, color = Color.White, fontWeight = FontWeight.SemiBold); Text(state.selectedNodeDetail, color = Muted, style = MaterialTheme.typography.bodySmall) }
                Icon(ShadowRayIcons.Tune, null, tint = Muted)
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TrafficCard("应用上传", state.upload, Modifier.weight(1f))
            TrafficCard("应用下载", state.download, Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Surface(color = Surface2, shape = RoundedCornerShape(14.dp)) { Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { Icon(icon, null, tint = Accent, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Column { Text(label, color = Muted, style = MaterialTheme.typography.labelSmall); Text(value, color = Color.White, style = MaterialTheme.typography.labelMedium) } } }
}

@Composable
private fun TrafficCard(label: String, value: String, modifier: Modifier) { Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = modifier) { Column(Modifier.padding(14.dp)) { Text(label, color = Muted, style = MaterialTheme.typography.labelSmall); Spacer(Modifier.height(5.dp)); Text(value, color = Color.White, fontWeight = FontWeight.SemiBold) } } }

@Composable
private fun NodesScreen(
    state: MainViewModel.UiState,
    model: MainViewModel,
    onSelect: (String) -> Unit,
    nativeAd: NativeAd?,
    modifier: Modifier,
) {
    var deleting by remember { mutableStateOf<ProxyNode?>(null) }
    var editing by remember { mutableStateOf<ProxyNode?>(null) }
    editing?.let { node ->
        NodeEditor(node, { model.replace(node, it) }) { editing = null }
    }
    deleting?.let { node ->
        AlertDialog(onDismissRequest = { deleting = null },
            title = { Text("删除节点？") }, text = { Text(node.name) },
            confirmButton = { TextButton(onClick = { model.remove(node); deleting = null }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
    }
    Column(modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 18.dp)) {
        Text("节点", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        ImportActions(!state.locked, model::importNodes)
        Text(when {
            state.vpn.busy -> "断开后可切换或管理节点"
            state.note.isNotEmpty() -> state.note
            state.nodes.isEmpty() -> "支持 VLESS、VMess、Trojan 和 Shadowsocks"
            else -> "点击节点选用，点击延迟通过节点测试 example.com"
        }, color = Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (nativeAd != null) item { NativeAdCard(nativeAd, Modifier.fillMaxWidth()) }
            items(state.nodes, key = { it.id }) { node ->
                val selected = node.id == state.selectedNodeId
                Card(colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFF2A2415) else Surface),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth().clickable(enabled = !state.locked) { onSelect(node.id) }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
                            Text(node.name, color = if (selected) Accent else Color.White, fontWeight = FontWeight.SemiBold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(node.detail, color = Muted, style = MaterialTheme.typography.bodySmall)
                            if (selected) Text("当前节点", color = Accent, style = MaterialTheme.typography.labelSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(enabled = !state.locked, onClick = { model.measure(node.id) }) { Text(node.latency) }
                        TextButton(enabled = !state.locked, onClick = { editing = node }) { Text("编辑") }
                        TextButton(enabled = !state.locked, onClick = { deleting = node }) { Text("删除", color = Muted) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    modifier: Modifier,
    showAdPrivacyOptions: Boolean,
    onAdPrivacyOptions: () -> Unit,
    state: MainViewModel.UiState,
    onIpv4Only: (Boolean) -> Unit,
    onSplitRouting: (Boolean) -> Unit,
    openNodes: () -> Unit,
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 18.dp)) {
        Text("设置", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(18.dp))
        Box(Modifier.clickable(onClick = openNodes)) { SettingsItem(ShadowRayIcons.Download, "导入节点", "扫码、图片、分享链接或 HTTPS 订阅") }
        val ipv4Only = state.selected?.ipv4Only ?: ProxyNode.DEFAULT_IPV4_ONLY
        Text("路由模式", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 16.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(true to "规则分流", false to "全局代理").forEach { (split, label) ->
                val active = split == state.splitRouting
                Button(onClick = { onSplitRouting(split) }, enabled = !state.locked,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (active) Accent else Surface2,
                        contentColor = if (active) Bg else Color.White,
                        disabledContainerColor = if (active) Accent.copy(alpha = .7f) else Surface2,
                        disabledContentColor = if (active) Bg else Muted
                    )) { Text(label) }
            }
        }
        Text(if (state.splitRouting) "中国大陆域名、IP 和局域网直连，其余走代理。"
            else "所有纳入 VPN 的流量都走代理。", color = Muted, style = MaterialTheme.typography.bodySmall)
        Text(if (state.vpn.busy) "断开后可切换模式" else "适用于所有节点，排除本应用",
            color = Muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("当前节点仅用 IPv4", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(when {
                    state.vpn.busy -> "断开 VPN 后可更改"
                    state.selected == null -> "导入节点后可更改"
                    else -> "默认开启，关闭后使用 IPv4 和 IPv6"
                }, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            androidx.compose.material3.Switch(checked = ipv4Only, onCheckedChange = onIpv4Only,
                enabled = !state.locked && state.selected != null)
        }
        SettingsItem(ShadowRayIcons.Server, "加密 DNS", if (state.splitRouting)
            "大陆域名优先使用阿里 DNS，其余通过节点解析" else "通过节点使用 HTTPS · Cloudflare / Google")
        RuleUpdates()
        if (showAdPrivacyOptions) {
            TextButton(onClick = onAdPrivacyOptions) { Text(stringResource(R.string.ad_privacy_options)) }
        }
        Spacer(Modifier.height(20.dp))
        Text("ShadowRay ${BuildConfig.VERSION_NAME}", color = Muted, style = MaterialTheme.typography.bodySmall)
        Text("基于 Xray-core 的 Android VPN 基座", color = Muted, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SettingsItem(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) { Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = Accent, modifier = Modifier.size(22.dp)); Spacer(Modifier.width(14.dp)); Column { Text(title, color = Color.White, fontWeight = FontWeight.SemiBold); Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall) } } }
@Composable
private fun RuleUpdates() {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { RuleStore(context) }
    val prefs = store.prefs
    var values by remember { mutableStateOf(prefs.all) }
    DisposableEffect(prefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> values = prefs.all }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        values = prefs.all
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val jobs by remember(context) {
        WorkManager.getInstance(context).getWorkInfosByTagFlow(RuleUpdater.TAG)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val running = jobs.any { it.state == WorkInfo.State.RUNNING }
    val auto = values["auto"] as? Boolean ?: true
    val wifi = values["wifi"] as? Boolean ?: true
    val date = remember { java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA) }
    fun time(key: String) = (values[key] as? Long)?.let { date.format(java.util.Date(it)) } ?: "暂无"
    Card(colors = CardDefaults.cardColors(containerColor = Surface2), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("分流规则库", color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(enabled = !running, onClick = { RuleUpdater.checkNow(context) }) {
                    Text(if (running) "检查中…" else "立即更新")
                }
            }
            Text("版本 ${store.version} · " + if (store.version == RuleStore.BUILTIN) "内置" else "在线更新",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每 24 小时自动检查", color = Color.White, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = auto, onCheckedChange = {
                    prefs.edit().putBoolean("auto", it).apply()
                    RuleUpdater.schedule(context)
                })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("仅在 Wi-Fi 下更新", color = Color.White, modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(checked = wifi, enabled = !running, onCheckedChange = {
                    prefs.edit().putBoolean("wifi", it).apply()
                    if (auto && !it) RuleUpdater.checkNow(context)
                })
            }
            Text(if (running) "正在检查或下载规则…" else values["status"] as? String ?: "等待首次检查",
                color = Accent, style = MaterialTheme.typography.bodySmall)
            Text("上次检查  ${time("checked")}\n上次更新  ${time("updated")}",
                color = Muted, style = MaterialTheme.typography.bodySmall)
            Text("GitHub · jsDelivr 备用源\n更新约 28 MB，下次连接生效",
                color = Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
