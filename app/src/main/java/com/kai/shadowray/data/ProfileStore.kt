package com.kai.shadowray.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 节点和选择状态保存在应用私有偏好中。出站配置包含凭据，禁止写入日志。 */
class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("shadowray", Context.MODE_PRIVATE)
    /** 分流模式是全局偏好，IPv4 开关随各节点保存。 */
    fun splitRouting() = prefs.getBoolean("splitRouting", true)
    fun setSplitRouting(enabled: Boolean) = prefs.edit().putBoolean("splitRouting", enabled).apply()

    /** 逐条恢复节点，单条损坏不会导致整份列表加载失败。 */
    fun loadNodes(): List<ProxyNode> {
        val array = runCatching { JSONArray(prefs.getString("nodes", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val obj = array.getJSONObject(i)
                if (!obj.has("outbound")) {
                    // 兼容早期只保存原始分享链接或占位信息的记录。
                    obj.optString("rawUri").takeIf { it.isNotBlank() }?.let { SubscriptionParser.parse(it).single() }
                } else ProxyNode(obj.getString("id"), obj.getString("name"), obj.getString("protocol"),
                    obj.getString("server"), obj.getInt("port"), obj.getString("outbound"),
                    ipv4Only = obj.optBoolean("ipv4Only", ProxyNode.DEFAULT_IPV4_ONLY))
            }.getOrNull()
        }.distinctBy { it.id }
    }

    /** 一次提交节点列表和选中标识，临时测速结果不写入磁盘。 */
    fun save(nodes: List<ProxyNode>, selected: String) {
        val array = JSONArray()
        nodes.forEach { node ->
            array.put(JSONObject().put("id", node.id).put("name", node.name)
                .put("protocol", node.protocol).put("server", node.server)
                .put("port", node.port).put("outbound", node.outbound).put("ipv4Only", node.ipv4Only))
        }
        prefs.edit().putString("nodes", array.toString()).putString("selected", selected).apply()
    }

    fun selectedId() = prefs.getString("selected", "").orEmpty()
    /** 只切换选中项时无需重新序列化整个列表。 */
    fun select(id: String) = prefs.edit().putString("selected", id).apply()
}
