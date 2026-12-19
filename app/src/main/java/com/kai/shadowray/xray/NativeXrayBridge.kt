package com.kai.shadowray.xray

import libXray.LibXray
import org.json.JSONObject
import org.json.JSONArray

/** 封装 libXray 的 JSON 调用边界，业务层无需处理原始响应结构。 */
object NativeXrayBridge {
    // libXray 在进程内共享一个实例，VPN、延迟探测和下载测试不能同时使用它。
    internal val sessionLock = kotlinx.coroutines.sync.Mutex()

    /** 按照绑定使用的 API 版本组装请求，统一检查核心返回状态。 */
    private fun call(method: String, payload: JSONObject = JSONObject()): JSONObject {
        val request = JSONObject().put("apiVersion", 3).put("method", method).put("payload", payload)
        val response = JSONObject(LibXray.invoke(request.toString()))
        // 原生错误可能带有节点凭据，禁止记录或直接展示原始响应。
        check(response.getBoolean("success")) { "Xray operation failed: $method" }
        return response.getJSONObject("data")
    }

    /** 批量转换分享链接，结果中的出站配置由解析器继续筛选。 */
    fun convert(text: String) = call("convertShareLinksToXrayJson",
        JSONObject().put("text", text)).getJSONArray("outbounds")

    fun version() = call("xrayVersion").getString("version")

    /** 延迟与面向用户的简短提示一起返回，失败值由节点模型解释。 */
    data class Check(val delay: Int, val message: String)

    // pingBatch 需要独占核心，只能在隧道停止后调用。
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
        // 仅将可识别的失败类别映射为提示，其他错误使用通用说明。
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

    /** 启动前由调用方准备完整的入站、出站和路由配置。 */
    fun start(config: String) {
        call("runXray", JSONObject().put("xrayJson", config))
        check(call("getXrayState").getBoolean("running"))
    }

    /** 停止进程内核心，外部适配进程由协议会话单独释放。 */
    fun stop() { call("stopXray") }
}
