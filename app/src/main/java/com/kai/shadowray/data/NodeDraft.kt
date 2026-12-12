package com.kai.shadowray.data

import com.kai.shadowray.xray.NativeXrayBridge
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Patches the imported outbound so extensions not displayed by the editor survive edits. */
class NodeDraft(private val original: ProxyNode) {
    private val base = JSONObject(original.outbound)
    private val stream = base.optJSONObject("streamSettings") ?: JSONObject()
    private val settings = base.getJSONObject("settings")
    val initial = buildMap<String, String> {
        put("name", original.name)
        put("address", original.server)
        put("port", original.port.toString())
        put("network", stream.optString("network", "raw"))
        put("security", stream.optString("security", "none"))
        for (key in listOf("id", "password", "method", "encryption", "flow", "security")) {
            put("auth.$key", settings.optString(key))
        }
        for (type in listOf("tls", "reality", "ws", "grpc", "httpupgrade", "xhttp", "kcp")) {
            val obj = stream.optJSONObject(type + "Settings") ?: continue
            for (key in obj.keys()) {
                val value = obj.get(key)
                put("$type.$key", if (value is JSONArray)
                    (0 until value.length()).joinToString(",") { value.getString(it) } else value.toString())
            }
        }
    }

    fun build(values: Map<String, String>): ProxyNode {
        fun field(key: String) = values[key].orEmpty().trim()
        val name = field("name")
        val address = field("address").removeSurrounding("[", "]")
        val port = field("port").toIntOrNull() ?: 0
        require(name.length in 1..100) { "节点名称需要 1 到 100 个字符" }
        require(address.isNotEmpty() && address.none { it.isWhitespace() || it in "/?#@[]" }) { "请输入服务器域名或 IP 地址" }
        require(port in 1..65535) { "端口范围为 1 到 65535" }
        val out = JSONObject(original.outbound)
        val auth = out.getJSONObject("settings").put("address", address).put("port", port)
        fun patch(obj: JSONObject, prefix: String, vararg fields: String) {
            for (key in fields) {
                val path = "$prefix.$key"
                val value = values[path].orEmpty()
                if (value == initial[path]) continue
                when {
                    value.isBlank() -> obj.remove(key)
                    key == "alpn" -> obj.put(key, JSONArray(value.split(',').map { it.trim() }.filter { it.isNotEmpty() }))
                    key == "multiMode" -> obj.put(key, value.toBooleanStrict())
                    key in setOf("mtu", "tti") -> obj.put(key, value.toIntOrNull() ?: error("请输入数字"))
                    else -> obj.put(key, if (key == "password") value else value.trim())
                }
            }
        }
        patch(auth, "auth", "id", "password", "method", "encryption", "flow", "security")
        when (original.protocol) {
            "vless", "vmess" -> require(auth.optString("id").isNotBlank()) { "请填写用户 ID" }
            else -> require(auth.optString("password").isNotBlank()) { "请填写密码" }
        }
        val transport = out.optJSONObject("streamSettings") ?: JSONObject()
        for (key in listOf("security", "network")) {
            val type = field(key)
            if (type != initial[key]) {
                transport.remove(initial.getValue(key) + "Settings")
                transport.put(key, type)
            }
            if (type == "none") continue
            val obj = transport.optJSONObject(type + "Settings") ?: JSONObject()
            when (type) {
                "tls" -> patch(obj, type, "serverName", "fingerprint", "alpn", "pinnedPeerCertSha256", "verifyPeerCertByName")
                "reality" -> {
                    patch(obj, type, "serverName", "fingerprint", "password", "shortId", "spiderX", "mldsa65Verify")
                    require(obj.optString("password").isNotBlank()) { "请填写 REALITY 公钥" }
                }
                "ws", "httpupgrade", "xhttp" -> patch(obj, type, "host", "path", "mode")
                "grpc" -> patch(obj, type, "serviceName", "authority", "multiMode")
                "kcp" -> patch(obj, type, "mtu", "tti")
            }
            if (obj.length() > 0) transport.put(type + "Settings", obj)
        }
        if (transport.length() > 0) out.put("streamSettings", transport)
        if (out.toString() == original.outbound) return original.copy(name = name)
        val validated = NativeXrayBridge.convert(JSONObject().put("outbounds", JSONArray().put(out)).toString())
            .getJSONObject(0).put("tag", "proxy")
        check(validated.getString("protocol") == original.protocol)
        val json = validated.toString()
        return original.copy(id = UUID.nameUUIDFromBytes(json.toByteArray()).toString(),
            name = name, server = address, port = port, outbound = json, latencyMs = 0)
    }
}
