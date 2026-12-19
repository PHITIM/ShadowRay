package com.kai.shadowray.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kai.shadowray.data.*
import com.kai.shadowray.vpn.ShadowRayVpnService
import com.kai.shadowray.vpn.TunnelStatus
import com.kai.shadowray.xray.NativeXrayBridge
import com.kai.shadowray.xray.BandwidthProbe
import com.kai.shadowray.xray.ProtocolSession
import java.util.Locale
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** 协调节点存储和界面操作，实时连接状态由 VPN 服务提供。 */
class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val state = MutableStateFlow(UiState())
    val uiState = combine(state, ShadowRayVpnService.status) { s, vpn -> s.copy(vpn = vpn) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, state.value)

    // 初始化在后台加载本地数据，原选择失效时回退到首个可用节点。
    init {
        viewModelScope.launch {
            val nodes = withContext(Dispatchers.IO) { store.loadNodes() }
            val version = withContext(Dispatchers.IO) { runCatching { NativeXrayBridge.version() }.getOrNull() }
            val id = nodes.find { it.id == store.selectedId() }?.id ?: nodes.firstOrNull()?.id.orEmpty()
            store.select(id)
            state.value = UiState(nodes, id, version, working = false, splitRouting = store.splitRouting())
        }
    }

    /** 连接和测速期间锁定选择，防止界面显示与实际出站不一致。 */
    fun selectNode(id: String) {
        if (uiState.value.locked) return
        store.select(id)
        state.update { it.copy(selectedNodeId = id, note = "") }
    }

    /** 保存全局路由模式，下次创建隧道时读取。 */
    fun setSplitRouting(enabled: Boolean) {
        if (uiState.value.locked) return
        store.setSplitRouting(enabled)
        state.update { it.copy(splitRouting = enabled) }
    }

    /** 仅替换当前节点的 IP 偏好，保留其他节点各自的设置。 */
    fun setIpv4Only(enabled: Boolean) {
        if (uiState.value.locked) return
        val selected = state.value.selected ?: return
        val nodes = state.value.nodes.map { if (it.id == selected.id) it.copy(ipv4Only = enabled) else it }
        store.save(nodes, selected.id)
        state.update { it.copy(nodes = nodes) }
    }

    /** 保存前检查重复和过期编辑，如果节点标识变化则同步更新选中项。 */
    fun replace(original: ProxyNode, edited: ProxyNode): String? {
        val current = state.value
        if (current.working || ShadowRayVpnService.status.value.busy) return "请先断开 VPN"
        if (current.nodes.none { it.id == original.id }) return "节点已不存在"
        if (current.nodes.any { it.id != original.id && it.id == edited.id }) return "已存在相同配置的节点"
        val nodes = current.nodes.map { if (it.id == original.id) edited else it }
        val id = if (current.selectedNodeId == original.id) edited.id else current.selectedNodeId
        store.save(nodes, id)
        state.update { it.copy(nodes = nodes, selectedNodeId = id, note = "节点已保存") }
        return null
    }

    /** 删除当前节点后优先选中剩余列表的第一项。 */
    fun remove(node: ProxyNode) {
        if (uiState.value.locked) return
        val left = state.value.nodes.filterNot { it.id == node.id }
        val id = if (node.id == state.value.selectedNodeId) left.firstOrNull()?.id.orEmpty() else state.value.selectedNodeId
        store.save(left, id)
        state.update { it.copy(nodes = left, selectedNodeId = id, note = "已删除") }
    }

    /** 异步解析成功后再合并，失败时保留原有节点和选中状态。 */
    fun importNodes(input: String) {
        if (uiState.value.locked) return
        state.update { it.copy(working = true, note = "正在解析…") }
        viewModelScope.launch {
            val imported = withContext(Dispatchers.IO) { runCatching { SubscriptionParser.parse(input) }.getOrNull() }
            if (imported == null) {
                state.update { it.copy(working = false, note = "导入失败，请检查分享链接或 HTTPS 订阅内容") }
                return@launch
            }
            val old = state.value.nodes
            // 已有节点排在前面，重复导入不会覆盖本机偏好。
            val nodes = (old + imported).distinctBy { it.id }
            val id = state.value.selectedNodeId.ifBlank { nodes.first().id }
            withContext(Dispatchers.IO) { store.save(nodes, id) }
            state.update { it.copy(nodes = nodes, selectedNodeId = id, working = false,
                note = "新增 ${nodes.size - old.size} 个 · 共 ${nodes.size} 个节点") }
        }
    }

    private var downloadJob: Job? = null

    /** 点击才下载样本，结果只在内存中保留。取消后等后台释放核心再解锁界面。 */
    fun testDownload(id: String) {
        if (state.value.working || ShadowRayVpnService.status.value.busy) return
        val node = state.value.nodes.firstOrNull { it.id == id } ?: return
        state.update { it.copy(working = true, testingId = id, note = "正在通过节点下载 Cloudflare 测试数据…") }
        downloadJob = viewModelScope.launch {
            var message = "已取消下载测速"
            var result: String? = null
            try {
                val speed = withContext(Dispatchers.IO) {
                    withNode(node) { BandwidthProbe.run(it.outbound) }
                }
                result = String.format(Locale.US, "%.1f Mbps", speed)
                message = "单连接下载 · $result"
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: java.net.SocketTimeoutException) {
                message = "下载测速超时，请稍后重试"
            } catch (_: Exception) {
                message = "下载测速失败，请检查节点或稍后重试"
            } finally {
                state.update { current ->
                    current.copy(working = false, testingId = null, note = message,
                        nodes = current.nodes.map { if (it.id == id) it.copy(download = result) else it })
                }
                downloadJob = null
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    /** 在后台线程独占核心，防止迟到的 VPN 授权回调与测速相互关闭对方的会话。 */
    private suspend fun <T> withNode(node: ProxyNode, test: suspend (ProtocolSession) -> T): T {
        check(NativeXrayBridge.sessionLock.tryLock())
        return try {
            ProtocolSession.open(getApplication(), node).use { test(it) }
        } finally {
            NativeXrayBridge.sessionLock.unlock()
        }
    }

    /** 测速复用正式连接的协议适配逻辑，结束后自动关闭临时会话。 */
    fun measure(id: String) {
        if (uiState.value.locked) return
        val node = state.value.nodes.first { it.id == id }
        state.update { it.copy(working = true, note = "正在通过节点访问 example.com…") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    withNode(node) {
                        NativeXrayBridge.checkOutbound(it.outbound.toString())
                    }
                }
                    .getOrElse { NativeXrayBridge.Check(-1, "无法执行测试，请先断开隧道并检查配置") }
            }
            state.update { s -> s.copy(working = false, note = result.message,
                nodes = s.nodes.map { if (it.id == id) it.copy(latencyMs = result.delay) else it }) }
        }
    }

    /** 页面从同一份状态推导按钮可用性、连接状态和提示文字。 */
    data class UiState(
        val nodes: List<ProxyNode> = emptyList(), val selectedNodeId: String = "",
        val version: String? = null, val working: Boolean = true, val note: String = "",
        val vpn: TunnelStatus = TunnelStatus(),
        val splitRouting: Boolean = true,
        val testingId: String? = null,
    ) {
        val mode get() = if (splitRouting) "规则分流" else "全局代理"
        val locked get() = working || vpn.busy
        val selected get() = nodes.find { it.id == selectedNodeId }
        val selectedNodeName get() = selected?.name ?: "选择节点"
        val selectedNodeDetail get() = selected?.detail ?: "扫码或粘贴链接导入"
        val connected get() = vpn.running
        val coreReady get() = version != null
        val message get() = when {
            vpn.message.isNotEmpty() -> vpn.message
            working -> "处理中…"
            !coreReady -> "无法加载 Xray 核心"
            selected == null -> "先添加一个节点"
            selected?.latencyMs == -1 -> "上次 HTTPS 测试失败，连接后可能无法上网"
            else -> "准备就绪"
        }
        /** 按每秒字节数选择显示单位，原始采样值仍供曲线使用。 */
        private fun speed(bytes: Long) = when {
            bytes >= 1048576 -> "%.1f MB/s".format(bytes / 1048576.0)
            bytes >= 1024 -> "%.1f KB/s".format(bytes / 1024.0)
            else -> "$bytes B/s"
        }
        val upload get() = speed(vpn.tx)
        val download get() = speed(vpn.rx)
    }
}
