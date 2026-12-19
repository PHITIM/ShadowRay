package com.kai.shadowray.data

/** 节点的显示信息与实际出站配置分开存放，编辑和选中操作通过标识关联。 */
data class ProxyNode(
    val id: String,
    val name: String,
    val protocol: String,
    val server: String,
    val port: Int,
    val outbound: String,
    val latencyMs: Int = 0,
    val ipv4Only: Boolean = DEFAULT_IPV4_ONLY,
    val download: String? = null, // 最近一次下载速率，不随节点持久化。
) {
    // 界面使用用户熟悉的协议名，配置仍使用核心协议标识。
    val title get() = when (protocol) {
        "socks" -> "SOCKS5"
        "hysteria" -> "Hysteria2"
        "wireguard" -> "WireGuard"
        else -> protocol.uppercase()
    }
    val detail get() = "$title · $server:$port"
    // 负数表示失败，零表示尚未测速，正数为毫秒延迟。
    val latency get() = when {
        latencyMs < 0 -> "测试失败"
        latencyMs == 0 -> "待测速"
        else -> "$latencyMs ms"
    }

    companion object {
        const val DEFAULT_IPV4_ONLY = true
        // 原生协议和扩展协议共同组成可识别的节点类型。
        val protocols = setOf("vless", "vmess", "trojan", "shadowsocks", "hysteria") + ExtraProtocols.fields.keys
    }
}
