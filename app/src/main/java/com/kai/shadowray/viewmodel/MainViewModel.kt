package com.kai.shadowray.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kai.shadowray.data.*
import com.kai.shadowray.vpn.ShadowRayVpnService
import com.kai.shadowray.vpn.TunnelStatus
import com.kai.shadowray.xray.NativeXrayBridge
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val store = ProfileStore(app)
    private val state = MutableStateFlow(UiState())
    val uiState = combine(state, ShadowRayVpnService.status) { s, vpn -> s.copy(vpn = vpn) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, state.value)

    init {
        viewModelScope.launch {
            val nodes = withContext(Dispatchers.IO) { store.loadNodes() }
            val version = withContext(Dispatchers.IO) { runCatching { NativeXrayBridge.version() }.getOrNull() }
            val id = nodes.find { it.id == store.selectedId() }?.id ?: nodes.firstOrNull()?.id.orEmpty()
            store.select(id)
            state.value = UiState(nodes, id, version, working = false, splitRouting = store.splitRouting())
        }
    }

    fun selectNode(id: String) {
        if (uiState.value.locked) return
        store.select(id)
        state.update { it.copy(selectedNodeId = id, note = "") }
    }

    fun setSplitRouting(enabled: Boolean) {
        if (uiState.value.locked) return
        store.setSplitRouting(enabled)
        state.update { it.copy(splitRouting = enabled) }
    }

    fun setIpv4Only(enabled: Boolean) {
        if (uiState.value.locked) return
        val selected = state.value.selected ?: return
        val nodes = state.value.nodes.map { if (it.id == selected.id) it.copy(ipv4Only = enabled) else it }
        store.save(nodes, selected.id)
        state.update { it.copy(nodes = nodes) }
    }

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

    fun remove(node: ProxyNode) {
        if (uiState.value.locked) return
        val left = state.value.nodes.filterNot { it.id == node.id }
        val id = if (node.id == state.value.selectedNodeId) left.firstOrNull()?.id.orEmpty() else state.value.selectedNodeId
        store.save(left, id)
        state.update { it.copy(nodes = left, selectedNodeId = id, note = "已删除") }
    }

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
            val nodes = (old + imported).distinctBy { it.id }
            val id = state.value.selectedNodeId.ifBlank { nodes.first().id }
            withContext(Dispatchers.IO) { store.save(nodes, id) }
            state.update { it.copy(nodes = nodes, selectedNodeId = id, working = false,
                note = "新增 ${nodes.size - old.size} 个 · 共 ${nodes.size} 个节点") }
        }
    }

    fun measure(id: String) {
        if (uiState.value.locked) return
        val node = state.value.nodes.first { it.id == id }
        state.update { it.copy(working = true, note = "正在通过节点访问 example.com…") }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { NativeXrayBridge.checkOutbound(node.outbound) }
                    .getOrElse { NativeXrayBridge.Check(-1, "无法执行测试，请先断开隧道并检查配置") }
            }
            state.update { s -> s.copy(working = false, note = result.message,
                nodes = s.nodes.map { if (it.id == id) it.copy(latencyMs = result.delay) else it }) }
        }
    }

    data class UiState(
        val nodes: List<ProxyNode> = emptyList(), val selectedNodeId: String = "",
        val version: String? = null, val working: Boolean = true, val note: String = "",
        val vpn: TunnelStatus = TunnelStatus(),
        val splitRouting: Boolean = true,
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
        private fun speed(bytes: Long) = when {
            bytes >= 1048576 -> "%.1f MB/s".format(bytes / 1048576.0)
            bytes >= 1024 -> "%.1f KB/s".format(bytes / 1024.0)
            else -> "$bytes B/s"
        }
        val upload get() = speed(vpn.tx)
        val download get() = speed(vpn.rx)
    }
}
