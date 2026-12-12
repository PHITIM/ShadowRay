package com.kai.shadowray.xray

import libXray.LibXray
import org.json.JSONObject
import org.json.JSONArray

object NativeXrayBridge {
    private fun call(method: String, payload: JSONObject = JSONObject()): JSONObject {
        val request = JSONObject().put("apiVersion", 3).put("method", method).put("payload", payload)
        val response = JSONObject(LibXray.invoke(request.toString()))
        // Native errors can include credentials. Don't log or display the raw response.
        check(response.getBoolean("success")) { "Xray operation failed: $method" }
        return response.getJSONObject("data")
    }

    fun convert(text: String) = call("convertShareLinksToXrayJson",
        JSONObject().put("text", text)).getJSONArray("outbounds")

    fun version() = call("xrayVersion").getString("version")

    data class Check(val delay: Int, val message: String)

    // pingBatch needs exclusive access to the core. Only run it with the tunnel stopped.
    fun checkOutbound(outbound: String): Check {
        val config = JSONObject().put("outbounds", JSONArray().put(JSONObject(outbound).put("tag", "proxy")))
        val item = JSONObject().put("xrayJson", config.toString()).put("outboundTag", "proxy")
        val payload = JSONObject().put("configs", JSONArray().put(item))
            .put("timeout", 8).put("url", "https://example.com/")
        val result = call("pingBatch", payload).getJSONArray("results").getJSONObject(0)
        if (result.getBoolean("success")) {
            val ms = result.getInt("delay").coerceAtLeast(1)
            return Check(ms, "节点已转发 HTTPS 请求 · $ms ms")
        }
        val error = result.optString("error").lowercase()
        val reason = when {
            "certificate" in error || "x509" in error -> "证书校验失败，请检查系统时间和节点域名"
            "timeout" in error || "deadline" in error -> "通过节点访问超时"
            "eof" in error || "reset" in error -> "连接提前关闭，请核对账号、传输参数和服务端状态"
            "refused" in error -> "连接被拒绝，请检查节点地址与端口"
            "no such host" in error -> "域名解析失败"
            else -> "HTTPS 测试失败，请检查节点与网络"
        }
        return Check(-1, reason)
    }

    fun start(config: String) {
        call("runXray", JSONObject().put("xrayJson", config))
        check(call("getXrayState").getBoolean("running"))
    }

    fun stop() { call("stopXray") }
}
