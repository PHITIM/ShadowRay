package com.kai.shadowray.data

import android.net.Uri
import android.net.InetAddresses
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

/** 将扩展协议转换为统一的可编辑字段，只向核心传递明确支持的参数。 */
object ExtraProtocols {
    // 字段表同时限定表单输入、持久化内容和辅助核心参数。
    val fields = mapOf(
        "socks" to listOf("user", "pass"),
        "http" to listOf("user", "pass"),
        "https" to listOf("user", "pass", "sni"),
        "tuic" to listOf("uuid", "password", "token", "sni", "alpn", "congestion-controller", "udp-relay-mode"),
        "ssr" to listOf("cipher", "password", "protocol", "protocol-param", "obfs", "obfs-param"),
        "wireguard" to listOf("secretKey", "publicKey", "preSharedKey", "local", "allowedIPs", "mtu", "keepAlive", "reserved")
    )
    val labels = mapOf(
        "user" to "用户名（可选）", "pass" to "密码（可选）", "password" to "密码",
        "token" to "TUIC v4 令牌", "uuid" to "TUIC v5 UUID", "sni" to "服务器名称 · SNI",
        "alpn" to "ALPN（逗号分隔）", "congestion-controller" to "拥塞控制", "udp-relay-mode" to "UDP 转发模式",
        "cipher" to "加密算法", "protocol" to "SSR 协议", "protocol-param" to "协议参数",
        "obfs" to "混淆方式", "obfs-param" to "混淆参数", "secretKey" to "本地私钥",
        "publicKey" to "对端公钥", "preSharedKey" to "预共享密钥（可选）",
        "local" to "隧道地址（逗号分隔）", "allowedIPs" to "AllowedIPs", "mtu" to "MTU",
        "keepAlive" to "保活间隔（秒）", "reserved" to "Reserved（3 个字节）"
    )
    /** 兼容普通 Base64 和分享链接常用的 URL 安全字母表。 */
    fun decode(value: String) = String(Base64.getDecoder().decode(value.replace('-', '+').replace('_', '/')), Charsets.UTF_8)
    private fun csv(text: String) = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    private fun endpoint(host: String, port: Int) = if (':' in host) "[$host]:$port" else "$host:$port"

    /** 先统一分享链接的协议别名，再按协议解析认证和传输参数。 */
    fun parse(link: String): ProxyNode {
        val scheme = link.substringBefore("://").lowercase()
        if (scheme == "ssr") return ssr(link.substringAfter("://"))
        val kind = when (scheme) {
            "socks5", "socks5h" -> "socks"
            "wg" -> "wireguard"
            "https-proxy" -> "https"
            else -> scheme
        }
        val uri = Uri.parse(link)
        fun param(vararg keys: String) = keys.firstNotNullOfOrNull { uri.getQueryParameter(it) }.orEmpty()
        // 拒绝请求跳过证书验证的配置。
        require(param("insecure", "allowInsecure", "skip-cert-verify").lowercase() in listOf("", "0", "false"))
        // 先用原始冒号划分凭据，再解码，避免误拆密码中的转义字符。
        val auth = uri.encodedUserInfo.orEmpty()
        val user = Uri.decode(auth.substringBefore(':'))
        val password = Uri.decode(auth.substringAfter(':', ""))
        val host = uri.host.orEmpty().removeSurrounding("[", "]")
        val port = if (uri.port == -1) when (kind) {
            "socks" -> 1080
            "http" -> 80
            "https", "tuic" -> 443
            else -> error("Port required")
        } else uri.port
        val values = when (kind) {
            "http", "https", "socks" -> {
                require(uri.path.orEmpty() in setOf("", "/"))
                // 部分 SOCKS 客户端把整组用户名和密码编码到同一个字段。
                val pair = if (kind == "socks" && ':' !in auth && user.isNotEmpty())
                    runCatching { decode(user).takeIf { ':' in it } }.getOrNull() else null
                mapOf("user" to (pair?.substringBefore(':') ?: user), "pass" to (pair?.substringAfter(':') ?: password),
                    "sni" to param("sni", "peer").ifBlank { host })
            }
            "tuic" -> {
                require(param("disable_sni", "disable-sni") !in listOf("1", "true"))
                // TUIC v5 使用 UUID 和密码，v4 只使用令牌。
                val v5 = ':' in auth
                mapOf("uuid" to if (v5) user else "", "password" to password, "token" to if (v5) "" else user,
                    "sni" to param("sni").ifBlank { host }, "alpn" to param("alpn").ifBlank { "h3" },
                    "congestion-controller" to param("congestion_control","congestion-controller","congestion").ifBlank { "cubic" },
                    "udp-relay-mode" to param("udp_relay_mode","udp-relay-mode").ifBlank { "native" })
            }
            "wireguard" -> mapOf("secretKey" to user, "publicKey" to param("publickey","publicKey","public-key","peerpublickey"),
                "preSharedKey" to param("presharedkey","preSharedKey","pre-shared-key"), "local" to param("address","ip","local_address"),
                "allowedIPs" to param("allowedIPs","allowedips").ifBlank { "0.0.0.0/0,::/0" },
                "keepAlive" to param("keepalive","persistentkeepalive").ifBlank { "0" },
                "mtu" to param("mtu").ifBlank { "1420" }, "reserved" to param("reserved"))
            else -> error("Unsupported URI")
        }
        return create(kind, uri.fragment.orEmpty(), host, port, values)
    }

    /** SSR 的外层链接和内部密码、备注分别进行 Base64 解码。 */
    private fun ssr(encoded: String): ProxyNode {
        val text = decode(encoded.substringBefore('#'))
        val parts = text.substringBefore("/?").trimEnd('/').split(':')
        // 从右侧定位固定数量的字段，保留 IPv6 地址内部的冒号。
        val i = parts.size - 5
        require(i >= 1)
        val query = Uri.parse("ssr://local/?" + text.substringAfter("/?", ""))
        fun value(key: String) = decode(query.getQueryParameter(key).orEmpty())
        return create("ssr", value("remarks"), parts.take(i).joinToString(":").removeSurrounding("[", "]"),
            parts[i].toInt(), mapOf("protocol" to parts[i+1], "cipher" to parts[i+2], "obfs" to parts[i+3],
                "password" to decode(parts[i+4]), "protocol-param" to value("protoparam"), "obfs-param" to value("obfsparam")))
    }

    /** 仅支持一个接口和一个对端，只读取连接参数，不执行配置中的脚本。 */
    fun wireGuardConfig(text: String): ProxyNode {
        require(text.length <= 65536)
        var section = ""
        val seen = mutableSetOf<String>()
        val values = mutableMapOf<String,String>()
        for (line in text.lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }) {
            if (line.startsWith("[")) {
                section = line.lowercase()
                require(section in setOf("[interface]", "[peer]") && seen.add(section))
                continue
            }
            require(section.isNotEmpty() && '=' in line)
            val key = line.substringBefore('=').trim().lowercase()
            val value = line.substringAfter('=').trim()
            // 允许地址和路由分多行书写，合并后交给同一套校验逻辑。
            if (key in setOf("address","allowedips") && key in values) values[key] = values.getValue(key) + "," + value
            else values[key] = value
        }
        require(seen.size == 2)
        val remote = values.getValue("endpoint")
        return create("wireguard", "", remote.substringBeforeLast(':').removeSurrounding("[", "]"),
            remote.substringAfterLast(':').toInt(), mapOf("secretKey" to values.getValue("privatekey"),
                "publicKey" to values.getValue("publickey"), "local" to values.getValue("address"),
                "preSharedKey" to values["presharedkey"].orEmpty(), "allowedIPs" to values.getValue("allowedips"),
                "mtu" to (values["mtu"] ?: "1420"), "keepAlive" to (values["persistentkeepalive"] ?: "0"),
                "reserved" to values["reserved"].orEmpty()))
    }

    /** 导入和手动编辑共用此入口，确保生成的节点格式一致。 */
    fun create(kind: String, name: String, host: String, port: Int, values: Map<String, String>): ProxyNode {
        require(host.isNotBlank() && host.none { it.isWhitespace() || it in "/?#@[]" } && port in 1..65535)
        val s = JSONObject().put("address",host).put("port",port)
        for (key in fields.getValue(kind)) {
            val v = values[key].orEmpty()
            if (v.isNotBlank()) s.put(key, v)
        }
        fun required(key: String) = s.optString(key).also { require(it.isNotBlank()) }
        when (kind) {
            "socks","http","https" -> require(!s.has("pass") || s.has("user"))
            "tuic" -> {
                if (s.has("token")) require(!s.has("uuid") && !s.has("password"))
                else {
                    require(UUID.fromString(required("uuid")).toString().equals(required("uuid"),true))
                    required("password")
                }
                require(required("congestion-controller") in setOf("cubic","bbr","new_reno"))
                require(required("udp-relay-mode") in setOf("native","quic"))
            }
            "ssr" -> listOf("password","cipher","protocol","obfs").forEach { required(it) }
            "wireguard" -> {
                // 统一为标准 Base64，拒绝长度错误和全零密钥。
                for (key in listOf("secretKey","publicKey","preSharedKey")) {
                    if (key == "preSharedKey" && !s.has(key)) continue
                    val bytes = Base64.getDecoder().decode(required(key).replace(' ', '+').replace('-', '+').replace('_','/'))
                    require(bytes.size == 32 && bytes.any { it.toInt() != 0 })
                    s.put(key, Base64.getEncoder().encodeToString(bytes))
                }
                // 隧道地址可以省略前缀长度，AllowedIPs 必须包含合法的网段前缀。
                for (key in listOf("local","allowedIPs")) {
                    val entries = csv(required(key))
                    require(entries.isNotEmpty())
                    for (entry in entries) {
                        val ip = entry.substringBefore('/')
                        require(InetAddresses.isNumericAddress(ip))
                        if ('/' in entry || key == "allowedIPs")
                            require(entry.substringAfter('/', "").toInt() in 0..(if (':' in ip) 128 else 32))
                    }
                }
                require(required("mtu").toInt() in 576..9000 && required("keepAlive").toInt() in 0..65535)
                if (s.has("reserved")) require(csv(required("reserved")).let { it.size == 3 && it.all { n -> n.toInt() in 0..255 } })
            }
        }
        // 以出站配置生成稳定标识，显示名称不参与去重。
        val json = JSONObject().put("protocol", kind).put("settings",s).put("tag","proxy").toString()
        return ProxyNode(UUID.nameUUIDFromBytes(json.toByteArray()).toString(),name.ifBlank { host }.take(100),kind,host,port,json)
    }

    /** 在连接或测速前，将编辑器的扁平字段转成 Xray 出站配置。 */
    fun xray(node: ProxyNode): JSONObject {
        val out = JSONObject(node.outbound)
        val s = out.getJSONObject("settings")
        when (node.protocol) {
            "https" -> {
                // HTTPS 代理沿用 HTTP 出站，在传输层启用 TLS。
                val tls = JSONObject().put("serverName",s.optString("sni").ifBlank { node.server })
                s.remove("sni")
                out.put("protocol","http").put("streamSettings",JSONObject().put("security","tls").put("tlsSettings",tls))
            }
            "wireguard" -> {
                val peer = JSONObject().put("endpoint",endpoint(node.server,node.port)).put("publicKey",s.getString("publicKey"))
                    .put("allowedIPs",JSONArray(csv(s.getString("allowedIPs")))).put("keepAlive",s.getInt("keepAlive"))
                if (s.has("preSharedKey")) peer.put("preSharedKey",s.getString("preSharedKey"))
                // 使用用户态 WireGuard，系统 VPN 接口由外层服务持有。
                val wg = JSONObject().put("noKernelTun",true).put("secretKey",s.getString("secretKey"))
                    .put("address",JSONArray(csv(s.getString("local")))).put("mtu",s.getInt("mtu"))
                    .put("peers",JSONArray().put(peer))
                if (s.has("reserved")) wg.put("reserved", JSONArray(csv(s.getString("reserved")).map { it.toInt() }))
                out.put("settings",wg)
            }
            "tuic", "ssr" -> error("Local adapter required")
        }
        return out
    }
}
