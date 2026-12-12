package com.kai.shadowray

private val ipv4 = Regex("""(?<!\d)(?:\d{1,3}\.){3}\d{1,3}(?!\d)""")
private val ipv6 = Regex("""[a-fA-F0-9:]*:[a-fA-F0-9:]*:[a-fA-F0-9:]*(?:\.\d{1,3}){0,3}""")

/** 仅替换名称中的地址，保留地区、端口和普通文本。 */
internal fun maskNodeIp(name: String): String {
    // 先匹配包含 IPv4 尾段的 IPv6 地址，避免分段遮盖后残留前缀。
    val text = ipv6.replace(name) { match ->
        val value = match.value
        val separators = value.count { it == ':' }
        if ("::" in value || separators >= 7 || (separators == 6 && '.' in value)) "****:****"
        else value
    }
    return ipv4.replace(text) { match ->
        if (match.value.split('.').all { it.toInt() <= 255 }) "***.***.***.***" else match.value
    }
}
