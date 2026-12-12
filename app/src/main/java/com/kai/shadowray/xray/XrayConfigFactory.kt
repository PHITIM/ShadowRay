package com.kai.shadowray.xray

import android.content.Context
import com.kai.shadowray.data.ProxyNode
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

object XrayConfigFactory {
    const val MTU = 1500
    val resolvers = listOf("1.1.1.1", "8.8.8.8")

    fun prepareRules(context: Context): File = com.kai.shadowray.rules.RuleStore(context).prepare()

    fun build(node: ProxyNode, fd: Int, ruleDirectory: File? = null): String {
        require(fd >= 0)
        val outbound = JSONObject(node.outbound)
        require(outbound.getString("protocol") in ProxyNode.protocols)
        val tun = JSONObject().put("protocol", "tun").put("tag", "vpn")
            .put("settings", JSONObject().put("name", "shadowray").put("mtu", MTU))
        // Only handle Android's configured resolvers. Remote DoH uses the default proxy
        // outbound, with literal IPs so the TLS connection needs no bootstrap lookup.
        val servers = JSONArray()
        if (ruleDirectory != null) {
            // Restricted to known mainland domains. Never use this server as a general fallback.
            servers.put(JSONObject().put("address", "https+local://223.5.5.5/dns-query")
                .put("domains", JSONArray().put("geosite:cn")).put("skipFallback", true).put("timeoutMs", 2500))
        }
        resolvers.forEach { ip ->
            servers.put(JSONObject().put("address", "https://$ip/dns-query").put("timeoutMs", 5500))
        }
        val dnsRule = JSONObject().put("type", "field").put("inboundTag", JSONArray().put("vpn"))
            .put("ip", JSONArray(resolvers)).put("port", "53").put("outboundTag", "dns-out")
        val dnsOut = JSONObject().put("protocol", "dns").put("tag", "dns-out").put("settings", JSONObject())
        val env = JSONObject().put("xray.tun.fd", fd.toString())
        val rules = JSONArray().put(dnsRule)
        // Unmatched traffic uses the first outbound, including connections with no visible domain.
        val outbounds = JSONArray().put(outbound.put("tag", "proxy")).put(dnsOut)
        if (ruleDirectory != null) {
            env.put("xray.location.asset", ruleDirectory.absolutePath)
            tun.put("sniffing", JSONObject().put("enabled", true).put("routeOnly", true)
                .put("destOverride", JSONArray().put("http").put("tls").put("quic")))
            outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
            fun direct() = JSONObject().put("type", "field").put("inboundTag", JSONArray().put("vpn"))
                .put("outboundTag", "direct")
            rules.put(direct().put("domain", JSONArray().put("geosite:cn").put("domain:cn").put("domain:lan").put("domain:local")))
            rules.put(direct().put("ip", JSONArray().put("geoip:private").put("geoip:cn")))
        }
        return JSONObject()
            .put("env", env)
            .put("log", JSONObject().put("loglevel", "none"))
            .put("dns", JSONObject().put("servers", servers)
                .put("queryStrategy", if (node.ipv4Only) "UseIPv4" else "UseIP"))
            .put("routing", JSONObject().put("domainStrategy", "AsIs").put("rules", rules))
            .put("inbounds", JSONArray().put(tun))
            .put("outbounds", outbounds).toString()
    }
}
