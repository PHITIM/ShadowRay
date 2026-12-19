package com.kai.shadowray

import android.content.Intent
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.text.style.TextOverflow
import android.net.VpnService
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import com.kai.shadowray.ui.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kai.shadowray.data.ProxyNode
import com.kai.shadowray.viewmodel.MainViewModel
import com.kai.shadowray.rules.RuleStore
import com.kai.shadowray.rules.RuleUpdater
import com.kai.shadowray.updates.AppUpdateWorker
import com.kai.shadowray.updates.UpdateStore
import com.kai.shadowray.updates.SoftwareUpdates
import androidx.compose.ui.platform.LocalContext
import androidx.work.WorkManager
import androidx.work.WorkInfo

/** 管理系统授权和服务启动，Compose 页面通过回调发出连接请求。 */
class MainActivity : ComponentActivity() {

    // 系统授权框是异步的，只有用户同意后才启动隧道。
    private val vpnLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) startVpnService()
        else Toast.makeText(this, "未授权 VPN，未启动连接", Toast.LENGTH_SHORT).show()
    }

    /** 把界面和规则更新调度绑定到应用入口。 */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RuleUpdater.schedule(applicationContext)
        AppUpdateWorker.schedule(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            ShadowRayTheme {
                val model: MainViewModel = viewModel()
                val state by model.uiState.collectAsStateWithLifecycle()
                ShadowRayApp(
                    state = state,
                    onToggle = {
                        if (state.connected) stopVpnService() else requestVpnPermission()
                    },
                    onSelectNode = model::selectNode,
                    model = model,
                )
            }
        }
    }

    /** 已有 VPN 授权时 prepare 返回空，可直接发起连接。 */
    private fun requestVpnPermission() {
        val intent = VpnService.prepare(this)
        if (intent == null) startVpnService() else vpnLauncher.launch(intent)
    }

    /** 交给前台服务管理长连接，避免页面销毁时丢失隧道。 */
    private fun startVpnService() {
        val intent = Intent(this, com.kai.shadowray.vpn.ShadowRayVpnService::class.java).apply {
            action = com.kai.shadowray.vpn.ShadowRayVpnService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
    }

    /** 断开请求交给服务处理，由会话统一释放核心和网卡。 */
    private fun stopVpnService() {
        startService(Intent(this, com.kai.shadowray.vpn.ShadowRayVpnService::class.java).apply {
            action = com.kai.shadowray.vpn.ShadowRayVpnService.ACTION_STOP
        })
    }
}

/** 三页共享同一份节点和隧道状态，底部导航只切换内容。 */
@Composable
private fun ShadowRayApp(
    state: MainViewModel.UiState,
    onToggle: () -> Unit,
    onSelectNode: (String) -> Unit,
    model: MainViewModel,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // 新版只在设置图标上放小圆点，不在连接或扫码过程中弹窗。
    val context = LocalContext.current.applicationContext
    val updates = remember(context) { UpdateStore(context) }
    fun hasNewVersion() = updates.current()?.newerThan(BuildConfig.VERSION_NAME) == true
    var hasUpdate by remember { mutableStateOf(hasNewVersion()) }
    DisposableEffect(updates) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            hasUpdate = hasNewVersion()
        }
        updates.prefs.registerOnSharedPreferenceChangeListener(listener)
        hasUpdate = hasNewVersion()
        onDispose { updates.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    Box(Modifier.fillMaxSize()) {
        TideBackdrop()
        Column(Modifier.safeDrawingPadding().widthIn(max = 640.dp).fillMaxSize()
            .align(Alignment.TopCenter), horizontalAlignment = Alignment.CenterHorizontally) {
            val content = Modifier.weight(1f)
            when (tab) {
            0 -> {
                HomeScreen(state, { if (state.selected == null) tab = 1 else onToggle() },
                    { tab = 1 }, { tab = 2 }, content)
            }
            1 -> {
                NodesScreen(state, model, onSelectNode, content)
            }
            else -> SettingsScreen(content, state,
                model::setIpv4Only, model::setSplitRouting) { tab = 1 }
            }
            GlassDock(tab, { tab = it }, Modifier.padding(horizontal = 20.dp, vertical = 10.dp), hasUpdate)
        }
    }
}

/** 统一页面标题和说明文字的间距。 */
@Composable
private fun PageTitle(title: String, detail: String = "") {
    Row(Modifier.fillMaxWidth().padding(bottom = 18.dp).heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (title == "节点") ShadowRayIcons.Globe else androidx.compose.material.icons.Icons.Outlined.Settings,
            null, Modifier.size(29.dp), tint = Ice)
        Spacer(Modifier.width(9.dp))
        Text(title, Modifier.weight(1f), fontSize = 25.sp, fontWeight = FontWeight.Bold)
        if (detail.isNotEmpty()) Text(detail, fontSize = 13.sp, color = Pearl)
    }
}

/** 节点列表按当前选择标记高亮，导入、编辑和测速受工作状态限制。 */
@Composable
private fun NodesScreen(
    state: MainViewModel.UiState,
    model: MainViewModel,
    onSelect: (String) -> Unit,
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
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            PageTitle("节点", "共 ${state.nodes.size} 个")
            ImportActions(!state.locked, model::importNodes)
            Text(when {
                state.vpn.busy -> "断开 VPN 后可切换或管理节点"
                state.note.isNotEmpty() -> state.note
                state.nodes.isEmpty() -> "支持 VLESS、VMess、Trojan、SS、SSR、Hysteria2、TUIC、WireGuard、SOCKS5 和 HTTP(S)"
                else -> "点选节点，点击延迟测试 HTTPS 连接"
            }, Modifier.padding(top = 13.dp), color = Pearl, style = MaterialTheme.typography.bodySmall)
            if (state.nodes.isNotEmpty() && !state.vpn.busy) {
                Text("下载测速经该节点访问 Cloudflare，每次最多读取 5 MiB。",
                    color = Pearl, style = MaterialTheme.typography.bodySmall)
            }
        }
        items(state.nodes, key = { it.id }) { node ->
            val selected = node.id == state.selectedNodeId
            Glass(Modifier.fillMaxWidth(), selected = selected) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                    Row(Modifier.fillMaxWidth().selectable(selected, enabled = !state.locked,
                        role = Role.RadioButton, onClick = { onSelect(node.id) }).padding(vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        RoundIcon(ShadowRayIcons.Globe, if (selected) Ice else Pearl)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(node.name, color = Color.White, fontWeight = FontWeight.SemiBold,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(node.detail, color = Pearl, style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.width(8.dp))
                        if (selected) Text("已选", color = Ice, fontSize = 13.sp)
                        else Box(Modifier.size(18.dp).border(1.dp,Pearl.copy(.55f),CircleShape))
                    }
                    HorizontalDivider(color = Color.White.copy(.16f))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = !state.locked, onClick = { model.measure(node.id) },
                            contentPadding = PaddingValues(0.dp)) {
                            Icon(ShadowRayIcons.Speed, null, Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(node.latency)
                        }
                        val testing = state.testingId == node.id
                        TextButton(enabled = testing || (!state.locked && state.coreReady),
                            onClick = { if (testing) model.cancelDownload() else model.testDownload(node.id) },
                            contentPadding = PaddingValues(horizontal = 6.dp)) {
                            Text(if (testing) "取消" else "测带宽")
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(enabled = !state.locked, onClick = { editing = node }) { Text("编辑") }
                        TextButton(enabled = !state.locked, onClick = { deleting = node },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("删除") }
                    }
                    if (state.testingId == node.id) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 14.dp), color = Ice)
                    } else node.download?.let { speed ->
                        Text("下载  $speed", Modifier.padding(bottom = 12.dp), color = Ice,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** 路由模式作用于全部节点，IPv4 偏好只作用于当前节点。 */
@Composable
private fun SettingsScreen(
    modifier: Modifier,
    state: MainViewModel.UiState,
    onIpv4Only: (Boolean) -> Unit,
    onSplitRouting: (Boolean) -> Unit,
    openNodes: () -> Unit,
) {
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)) {
        PageTitle("设置")
        Glass(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Text("路由模式", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Row(Modifier.padding(vertical = 12.dp).fillMaxWidth().clip(CircleShape)
                    .background(Ink.copy(.45f)).padding(4.dp).selectableGroup()) {
                    listOf(true to "规则分流", false to "全局代理").forEach { (split, label) ->
                        val active = split == state.splitRouting
                        Box(Modifier.weight(1f).clip(CircleShape)
                            .background(if (active) Ice.copy(.24f) else Color.Transparent)
                            .border(1.dp, if (active) Ice.copy(.36f) else Color.Transparent, CircleShape)
                            .selectable(active, enabled = !state.locked, role = Role.RadioButton) { onSplitRouting(split) }
                            .heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) Color.White else Pearl, fontSize = 14.sp)
                        }
                    }
                }
                Text(if (state.splitRouting) "中国大陆域名、IP 和局域网直连，其余走代理。"
                    else "所有纳入 VPN 的流量都走代理。", color = Pearl, style = MaterialTheme.typography.bodySmall)
                Text(if (state.vpn.busy) "断开后可切换模式" else "适用于所有节点，排除本应用",
                    color = Pearl, style = MaterialTheme.typography.bodySmall)
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Color.White.copy(.16f))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("当前节点仅用 IPv4", fontWeight = FontWeight.Medium)
                        Text(when {
                            state.vpn.busy -> "断开 VPN 后可更改"
                            state.selected == null -> "导入节点后可更改"
                            else -> "关闭后使用 IPv4 和 IPv6"
                        }, color = Pearl, style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(checked = state.selected?.ipv4Only ?: ProxyNode.DEFAULT_IPV4_ONLY,
                        onCheckedChange = onIpv4Only, enabled = !state.locked && state.selected != null)
                }
                HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Color.White.copy(.16f))
                Text("加密 DNS", fontWeight = FontWeight.Medium)
                Text(if (state.splitRouting) "大陆域名优先使用阿里 DNS，其余通过节点解析"
                    else "通过节点使用 HTTPS · Cloudflare / Google", color = Pearl, style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(14.dp))
        RuleUpdates()
        Spacer(Modifier.height(14.dp))
        SoftwareUpdates(state.vpn.busy)
        Spacer(Modifier.height(14.dp))
        Glass(Modifier.fillMaxWidth()) {
            Row(Modifier.clickable(onClick = openNodes).fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("导入节点", Modifier.weight(1f), fontWeight = FontWeight.Medium)
                Icon(ShadowRayIcons.Next, null, Modifier.size(18.dp), tint = Pearl)
            }
        }
        Spacer(Modifier.height(20.dp))
        // 版本信息只放在设置页末尾，避免占用标题栏。
        val core = state.version?.let { "  ·  Xray $it" }.orEmpty()
        Text("ShadowRay ${BuildConfig.VERSION_NAME}$core", modifier = Modifier.align(Alignment.CenterHorizontally),
            color = Pearl.copy(alpha = .76f), style = MaterialTheme.typography.labelSmall)

    }
}

/** 规则版本和检查结果来自偏好存储，任务运行状态来自 WorkManager。 */
@Composable
private fun RuleUpdates() {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { RuleStore(context) }
    val prefs = store.prefs
    var values by remember { mutableStateOf(prefs.all) }
    DisposableEffect(prefs) {
        // 监听后台任务写入的偏好，退出页面时由 DisposableEffect 解除监听。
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
    Glass(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("分流规则库", fontSize = 17.sp, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(enabled = !running, onClick = { RuleUpdater.checkNow(context) }) {
                    Text(if (running) "检查中…" else "立即更新")
                }
            }
            Text("版本 ${store.version} · " + if (store.version == RuleStore.BUILTIN) "内置" else "在线更新",
                color = Pearl, style = MaterialTheme.typography.bodySmall)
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
                    // 解除仅 Wi-Fi 限制后立即检查，避免等到下个周期。
                    if (auto && !it) RuleUpdater.checkNow(context)
                })
            }
            Text(if (running) "正在检查或下载规则…" else values["status"] as? String ?: "等待首次检查",
                color = Ice, style = MaterialTheme.typography.bodySmall)
            Text("上次检查  ${time("checked")}\n上次更新  ${time("updated")}",
                color = Pearl, style = MaterialTheme.typography.bodySmall)
            Text("GitHub · jsDelivr 备用源\n更新约 28 MB，下次连接生效",
                color = Pearl, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
