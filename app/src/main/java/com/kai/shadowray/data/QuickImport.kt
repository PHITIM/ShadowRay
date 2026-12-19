package com.kai.shadowray.data

import java.net.URI

/** 快速导入沿用手动表单的 HTTPS 判断规则，避免把代理地址误当作订阅访问。 */
internal object QuickImport {
    fun isProxy(text: String): Boolean {
        if (!text.startsWith("https://") || '\n' in text || '\r' in text) return false
        val uri = runCatching { URI(text) }.getOrNull() ?: return false
        return uri.rawAuthority?.contains('@') == true ||
            (uri.port > 0 && uri.rawPath.orEmpty() in setOf("", "/") && uri.rawQuery == null)
    }

    /** 普通 HTTPS 链接按订阅处理，批量文本和 Base64 内容留给原解析器。 */
    fun prepare(input: String, asProxy: Boolean? = null): String {
        val text = input.trim().removePrefix("\uFEFF").trim()
        return if (text.startsWith("https://") && (asProxy ?: isProxy(text)))
            "https-proxy://" + text.removePrefix("https://")
        else text
    }
}
