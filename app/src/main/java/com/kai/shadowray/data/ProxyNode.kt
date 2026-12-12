package com.kai.shadowray.data

data class ProxyNode(
    val id: String,
    val name: String,
    val protocol: String,
    val server: String,
    val port: Int,
    val outbound: String,
    val latencyMs: Int = 0,
    val ipv4Only: Boolean = DEFAULT_IPV4_ONLY,
) {
    val detail get() = "${protocol.uppercase()} · $server:$port"
    val latency get() = when {
        latencyMs < 0 -> "测试失败"
        latencyMs == 0 -> "待测速"
        else -> "$latencyMs ms"
    }

    companion object {
        const val DEFAULT_IPV4_ONLY = true
        val protocols = setOf("vless", "vmess", "trojan", "shadowsocks")
    }
}
