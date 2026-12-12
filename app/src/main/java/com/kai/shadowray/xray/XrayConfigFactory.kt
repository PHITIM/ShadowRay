package com.kai.shadowray.xray

import android.content.Context
import com.kai.shadowray.data.ProxyNode
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/** 集中生成 Xray 配置，保持系统 VPN 和核心内的网卡参数一致。 */
object XrayConfigFactory {
    const val MTU = 1500
    val resolvers = listOf("1.1.1.1", "8.8.8.8")

    fun prepareRules(context: Context): File = com.kai.shadowray.rules.RuleStore(context).prepare()

    /** 传入规则目录时启用分流，空目录参数表示全局代理。 */
    fun build(node: ProxyNode, fd: Int, ruleDirectory: File? = null,
              outbound: JSONObject = com.kai.shadowray.data.ExtraProtocols.xray(node)): String {
        require(fd >= 0)
        require(outbound.getString("protocol") in ProxyNode.protocols)
        val tun = JSONObject().put("protocol", "tun").put("tag", "vpn")
            .put("settings", JSONObject().put("name", "shadowray").put("mtu", MTU))
        // 只接管系统 VPN 指定的 DNS 服务器，远程加密解析走默认代理出站。
        // 使用 IP 地址作为解析端点，避免首次解析依赖尚未就绪的 DNS。
        val servers = JSONArray()
        if (ruleDirectory != null) {
            // 本地解析器仅处理已知国内域名，禁止作为普通查询的备用服务器。
            servers.put(JSONObject().put("address", "https+local://223.5.5.5/dns-query")
                .put("domains", JSONArray().put("geosite:cn")).put("skipFallback", true).put("timeoutMs", 2500))
        }
        resolvers.forEach { ip ->
            servers.put(JSONObject().put("address", "https://$ip/dns-query").put("timeoutMs", 5500))
        }
        val dnsRule = JSONObject().put("type", "field").put("inboundTag", JSONArray().put("vpn"))
            .put("ip", JSONArray(resolvers)).put("port", "53").put("outboundTag", "dns-out")
        val dnsOut = JSONObject().put("protocol", "dns").put("tag", "dns-out").put("settings", JSONObject())
        // 通过环境参数传递已建立的 TUN 文件描述符，不重复创建网卡。
        val env = JSONObject().put("xray.tun.fd", fd.toString())
        val rules = JSONArray().put(dnsRule)
        // 未命中的流量默认使用首个出站，因此必须将代理放在第一位。
        val outbounds = JSONArray().put(outbound.put("tag", "proxy")).put(dnsOut)
        if (ruleDirectory != null) {
            env.put("xray.location.asset", ruleDirectory.absolutePath)
            tun.put("sniffing", JSONObject().put("enabled", true).put("routeOnly", true)
                .put("destOverride", JSONArray().put("http").put("tls").put("quic")))
            outbounds.put(JSONObject().put("tag", "direct").put("protocol", "freedom"))
            /** 直连规则限定为 VPN 入站，避免改变核心自身发起的请求路径。 */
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
