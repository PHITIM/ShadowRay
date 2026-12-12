package com.kai.shadowray.data

import com.kai.shadowray.xray.NativeXrayBridge
import java.net.URL
import java.util.Base64
import java.util.UUID
import javax.net.ssl.HttpsURLConnection

object SubscriptionParser {
    private const val LIMIT = 1024 * 1024

    fun links(source: String): List<String> {
        require(source.length <= LIMIT)
        val text = if ("://" in source) source else {
            val encoded = source.filterNot(Char::isWhitespace).replace('-', '+').replace('_', '/')
            String(Base64.getDecoder().decode(encoded), Charsets.UTF_8)
        }
        return text.lineSequence().map(String::trim).filter {
            it.length in 8..16384 && it.substringBefore("://") in setOf("vless", "vmess", "trojan", "ss")
        }.distinct().take(501).toList().also { require(it.size in 1..500) }
    }

    private fun fetch(url: String): String {
        val connection = URL(url).openConnection() as HttpsURLConnection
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

    // libXray v3 accepts VMess URIs. Older QR encoders wrap a JSON object in Base64.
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

    fun parse(input: String): List<ProxyNode> {
        val source = input.trim()
        val lines = links(if (source.startsWith("https://")) fetch(source) else source)
            .mapNotNull { runCatching { normalize(it) }.getOrNull() }
        val array = NativeXrayBridge.convert(lines.joinToString("\n"))
        return (0 until array.length()).mapNotNull { index ->
            val out = array.getJSONObject(index)
            val protocol = out.getString("protocol")
            val settings = out.getJSONObject("settings")
            val server = settings.optString("address")
            val port = settings.optInt("port")
            if (protocol !in ProxyNode.protocols || server.isBlank() || port !in 1..65535) return@mapNotNull null
            val name = out.optString("tag").ifBlank { server }.take(100)
            out.put("tag", "proxy")
            val json = out.toString()
            ProxyNode(UUID.nameUUIDFromBytes(json.toByteArray()).toString(), name, protocol, server, port, json)
        }.distinctBy { it.id }.also { require(it.isNotEmpty()) }
    }
}
