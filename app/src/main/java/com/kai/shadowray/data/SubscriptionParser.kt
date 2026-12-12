package com.kai.shadowray.data

import com.kai.shadowray.xray.NativeXrayBridge
import java.net.URL
import java.util.Base64
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

/** 统一处理扫码、粘贴、文件和远端订阅输入，联网解析由调用方放在后台执行。 */
object SubscriptionParser {
    private const val LIMIT = 1024 * 1024
    private val nativeSchemes = setOf("vless","vmess","trojan","ss","hy2","hysteria2")
    private val schemes = nativeSchemes + ExtraProtocols.fields.keys + setOf("socks5","socks5h","wg","https-proxy")

    /** 先判断是否需要解码整个订阅，再按行筛选和去重。 */
    fun links(source: String): List<String> {
        require(source.length <= LIMIT)
        val text = if ("://" in source) source else {
            val encoded = source.filterNot(Char::isWhitespace).replace('-', '+').replace('_', '/')
            String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        }
        // 最多多保留一条用于检测超限，避免静默截断用户的订阅。
        return text.lineSequence().map(String::trim).filter {
            it.length in 8..16384 && "://" in it && it.substringBefore("://") in schemes &&
                (!it.startsWith("http://") || Regex("http://[^/]+:[0-9]+.*").matches(it))
        }.distinct().take(501).toList().also { require(it.size in 1..500) }
    }

    /** 只读取原 HTTPS 地址，禁用重定向，限制响应等待时间和正文大小。 */
    private fun fetch(url: String): String {
        val target = URL(url)
        require(target.userInfo == null)
        val connection = target.openConnection() as HttpsURLConnection
        return try {
            connection.connectTimeout = 8000
            connection.readTimeout = 10000
            connection.instanceFollowRedirects = false
            require(connection.responseCode == 200)
            connection.inputStream.bufferedReader().use { reader ->
                val data = CharArray(LIMIT + 1)
                var count = 0
                while (count <= LIMIT) {
                    val n = reader.read(data, count, data.size - count)
                    if (n < 0) break
                    count += n
                }
                require(count <= LIMIT)
                String(data, 0, count)
            }
        } finally { connection.disconnect() }
    }

    // 旧版 VMess 二维码把 JSON 编成 Base64，先转换为 libXray v3 可识别的 URI。
    private fun normalize(link: String): String {
        if (!link.startsWith("vmess://") || '@' in link.substringBefore('#')) return link
        val data = link.removePrefix("vmess://").substringBefore('#').replace('-', '+').replace('_', '/')
        val json = org.json.JSONObject(String(Base64.getDecoder().decode(data), Charsets.UTF_8))
        require(json.optInt("aid", 0) == 0)
        val host = json.getString("add").removeSurrounding("[", "]")
        require(host.matches(Regex("[a-zA-Z0-9.:-]+")))
        val port = json.getInt("port")
        require(port in 1..65535)
        val id = UUID.fromString(json.getString("id"))
        val server = if (':' in host) "[$host]" else host
        val network = json.optString("net").ifBlank { "tcp" }
        val security = json.optString("tls").ifBlank { "none" }
        require(security in setOf("tls", "none"))
        val uri = android.net.Uri.parse("vmess://$id@$server:$port").buildUpon()
            .appendQueryParameter("encryption", json.optString("scy").ifBlank { "auto" })
            .appendQueryParameter("type", network).appendQueryParameter("security", security)
        for (key in listOf("sni", "alpn", "fp", "host", "path", "type")) {
            val value = json.optString(key)
            if (value.isBlank() || value == "none") continue
            // 旧版 gRPC 复用了路径和类型字段，转换时恢复成对应的参数名。
            val name = when {
                key == "path" && network == "grpc" -> "serviceName"
                key == "type" && network == "grpc" -> "mode"
                key == "type" -> "headerType"
                else -> key
            }
            uri.appendQueryParameter(name, value)
        }
        return uri.fragment(json.optString("ps")).build().toString()
    }

    /** 解析本地配置或订阅，至少得到一个有效节点才算成功。 */
    fun parse(input: String): List<ProxyNode> {
        val source = input.trim()
        if (source.startsWith("[Interface]", true)) return listOf(ExtraProtocols.wireGuardConfig(source))
        // 只有单条不带凭据的 HTTPS 地址默认按订阅处理，显式代理使用独立前缀。
        val singleHttps = source.startsWith("https://") && '\n' !in source && '\r' !in source
        val subscription = singleHttps && !source.substringAfter("://").substringBefore('/').contains('@')
        val data = if (subscription) fetch(source) else source
        if (data.trimStart().startsWith("[Interface]", true)) return listOf(ExtraProtocols.wireGuardConfig(data.trim()))
        val lines = links(data)
            .mapNotNull { runCatching { normalize(it) }.getOrNull() }
        // 由 libXray 批量转换原生链接，其他协议走应用内的字段解析器。
        val (native, extra) = lines.partition { it.substringBefore("://") in nativeSchemes }
        val custom = extra.mapNotNull { runCatching { ExtraProtocols.parse(it) }.getOrNull() }
        val array = if (native.isEmpty()) org.json.JSONArray() else runCatching {
            NativeXrayBridge.convert(native.joinToString("\n"))
        }.getOrElse { org.json.JSONArray() }
        val converted = (0 until array.length()).mapNotNull { index ->
            val out = array.getJSONObject(index)
            val protocol = out.getString("protocol")
            val settings = out.getJSONObject("settings")
            val server = settings.optString("address")
            val port = settings.optInt("port")
            if (protocol !in ProxyNode.protocols || server.isBlank() || port !in 1..65535) return@mapNotNull null
            // 先取出显示名称，再统一路由标签，避免节点改名产生重复配置。
            val name = out.optString("tag").ifBlank { server }.take(100)
            out.put("tag", "proxy")
            val json = out.toString()
            ProxyNode(UUID.nameUUIDFromBytes(json.toByteArray()).toString(), name, protocol, server, port, json)
        }
        return (converted + custom).distinctBy { it.id }.also { require(it.isNotEmpty()) }
    }
}
