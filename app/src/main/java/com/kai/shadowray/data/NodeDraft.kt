package com.kai.shadowray.data

import com.kai.shadowray.xray.NativeXrayBridge
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 在原始出站配置上应用改动，保留表单未展示的扩展参数。 */
class NodeDraft(private val original: ProxyNode) {
    private val base = JSONObject(original.outbound)
    private val stream = base.optJSONObject("streamSettings") ?: JSONObject()
    private val settings = base.getJSONObject("settings")
    // 按认证、传输、安全层给字段加前缀，避免同名字段相互覆盖。
    val initial = buildMap<String, String> {
        put("name", original.name)
        put("address", original.server)
        put("port", original.port.toString())
        put("network", stream.optString("network", "raw"))
        put("security", stream.optString("security", "none"))
        for (key in listOf("id", "password", "method", "encryption", "flow", "security")) {
            put("auth.$key", settings.optString(key))
        }
        for (key in ExtraProtocols.fields[original.protocol].orEmpty()) put("extra.$key",settings.optString(key))
        for (type in listOf("tls", "reality", "ws", "grpc", "httpupgrade", "xhttp", "kcp", "hysteria")) {
            val obj = stream.optJSONObject(type + "Settings") ?: continue
            for (key in obj.keys()) {
                val value = obj.get(key)
                put("$type.$key", if (value is JSONArray)
                    (0 until value.length()).joinToString(",") { value.getString(it) } else value.toString())
            }
        }
    }

    /** 保存前先校验公共字段，再分派到对应协议的配置构造器。 */
    fun build(values: Map<String, String>): ProxyNode {
        fun field(key: String) = values[key].orEmpty().trim()
        val name = field("name")
        val address = field("address").removeSurrounding("[", "]")
        val port = field("port").toIntOrNull() ?: 0
        require(name.length in 1..100) { "节点名称需要 1 到 100 个字符" }
        require(address.isNotEmpty() && address.none { it.isWhitespace() || it in "/?#@[]" }) { "请输入服务器域名或 IP 地址" }
        require(port in 1..65535) { "端口范围为 1 到 65535" }
        ExtraProtocols.fields[original.protocol]?.let { keys ->
            val options = keys.associateWith { values["extra.$it"].orEmpty() }
            return ExtraProtocols.create(original.protocol, name, address, port, options).copy(ipv4Only = original.ipv4Only)
        }
        val out = JSONObject(original.outbound)
        val auth = out.getJSONObject("settings").put("address", address).put("port", port)
        /** 逐项比较初始值，未修改的字段沿用原 JSON 的值和类型。 */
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
            "hysteria" -> require(field("hysteria.auth").isNotEmpty()) { "请填写认证密码" }
            else -> require(auth.optString("password").isNotBlank()) { "请填写密码" }
        }
        val transport = out.optJSONObject("streamSettings") ?: JSONObject()
        // 切换传输或安全方式时清理旧参数，避免新旧配置同时生效。
        for (key in listOf("security", "network")) {
            val type = field(key)
            if (type != initial[key]) {
                transport.remove(initial.getValue(key) + "Settings")
                transport.put(key, type)
            }
            if (type == "none") continue
            val obj = transport.optJSONObject(type + "Settings") ?: JSONObject()
            when (type) {
                "hysteria" -> patch(obj, type, "auth")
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
        // 只改名称时保留原标识和测速结果，配置变化时重新验证。
        if (out.toString() == original.outbound) return original.copy(name = name)
        val validated = NativeXrayBridge.convert(JSONObject().put("outbounds", JSONArray().put(out)).toString())
            .getJSONObject(0).put("tag", "proxy")
        check(validated.getString("protocol") == original.protocol)
        val json = validated.toString()
        return original.copy(id = UUID.nameUUIDFromBytes(json.toByteArray()).toString(),
            name = name, server = address, port = port, outbound = json, latencyMs = 0, download = null)
    }
}
