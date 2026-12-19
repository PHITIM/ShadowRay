package com.kai.shadowray.xray

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** 使用独立的本地 HTTP 入口，让下载经过指定节点，不改变系统 VPN 或选中节点。 */
internal object BandwidthProbe {
    private const val HOST = "speed.cloudflare.com"
    private const val LOOPBACK = "127.0.0.1"

    fun config(port: Int, outbound: JSONObject): String {
        val inbound = JSONObject().put("listen", LOOPBACK).put("port", port)
            .put("protocol", "http").put("tag", "sample").put("settings", JSONObject())
        // 仅允许测速域名的 443 端口，其他目标默认拒绝。配置中不提供直连回退。
        val deny = JSONObject().put("protocol", "blackhole").put("tag", "reject")
        val rule = JSONObject().put("type", "field").put("inboundTag", JSONArray().put("sample"))
            .put("domain", JSONArray().put("full:$HOST")).put("port", "443").put("outboundTag", "proxy")
        return JSONObject().put("log", JSONObject().put("loglevel", "none"))
            .put("inbounds", JSONArray().put(inbound))
            .put("outbounds", JSONArray().put(deny).put(outbound.put("tag", "proxy")))
            .put("routing", JSONObject().put("rules", JSONArray().put(rule))).toString()
    }

    /** 调用方持有核心使用权并负责释放节点适配器。 */
    suspend fun run(outbound: JSONObject): Double {
        val context = currentCoroutineContext()
        val local = InetAddress.getByName(LOOPBACK)
        val port = ServerSocket(0, 1, local).use { it.localPort }
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress(local, port))
        val url = URL("https://$HOST/__down?bytes=${DownloadSample.BYTES}")
        val connection = url.openConnection(proxy) as HttpsURLConnection
        try {
            context.ensureActive()
            NativeXrayBridge.start(config(port, outbound))
            connection.connectTimeout = 6000
            connection.readTimeout = 5000
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Cache-Control", "no-store")
            connection.setRequestProperty("Connection", "close")
            check(connection.responseCode == 200)
            check(connection.contentLengthLong in listOf(-1L, DownloadSample.BYTES.toLong()))
            check(connection.contentEncoding.let { it == null || it.equals("identity", true) })
            return connection.inputStream.use { stream ->
                DownloadSample.measure(stream) { context.ensureActive() }
            }
        } finally {
            try { connection.disconnect() } finally { NativeXrayBridge.stop() }
        }
    }
}
