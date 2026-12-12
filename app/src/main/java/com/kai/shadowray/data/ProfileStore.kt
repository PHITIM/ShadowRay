package com.kai.shadowray.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class ProfileStore(context: Context) {
    private val prefs = context.getSharedPreferences("shadowray", Context.MODE_PRIVATE)
    fun splitRouting() = prefs.getBoolean("splitRouting", true)
    fun setSplitRouting(enabled: Boolean) = prefs.edit().putBoolean("splitRouting", enabled).apply()

    fun loadNodes(): List<ProxyNode> {
        val array = runCatching { JSONArray(prefs.getString("nodes", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until array.length()).mapNotNull { i ->
            runCatching {
                val obj = array.getJSONObject(i)
                if (!obj.has("outbound")) {
                    // Previous builds used placeholders or stored the original link.
                    obj.optString("rawUri").takeIf { it.isNotBlank() }?.let { SubscriptionParser.parse(it).single() }
                } else ProxyNode(obj.getString("id"), obj.getString("name"), obj.getString("protocol"),
                    obj.getString("server"), obj.getInt("port"), obj.getString("outbound"),
                    ipv4Only = obj.optBoolean("ipv4Only", ProxyNode.DEFAULT_IPV4_ONLY))
            }.getOrNull()
        }.distinctBy { it.id }
    }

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
    fun select(id: String) = prefs.edit().putString("selected", id).apply()
}
