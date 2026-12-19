package com.kai.shadowray

import com.kai.shadowray.data.QuickImport
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickImportTest {
    /** 相机、相册和剪贴板输入可能带空白、换行或文本标记。 */
    @Test fun trimsSingleNodeWithoutChangingParameters() {
        val node = "hy2://sample@example.org:443?sni=example.org#测试"
        assertEquals(node, QuickImport.prepare(" \uFEFF$node\r\n"))
    }

    @Test fun keepsSubscriptionAndMixedLists() {
        val subscription = "https://example.org:8443/sub?token=example"
        val list = "https://example.org:443\nsocks5://example.org:8080"
        assertEquals(subscription, QuickImport.prepare(subscription))
        assertEquals(list, QuickImport.prepare(list))
        assertEquals("YWJjZA==", QuickImport.prepare("YWJjZA=="))
    }

    /** 显式端口和账号可识别为代理，手动模式仍允许改选。 */
    @Test fun distinguishesProxyFromSubscription() {
        assertEquals("https-proxy://user:p%40ss@example.org", QuickImport.prepare("https://user:p%40ss@example.org"))
        assertEquals("https-proxy://[2001:db8::1]:443", QuickImport.prepare("https://[2001:db8::1]:443"))
        assertEquals("https://example.org:443", QuickImport.prepare("https://example.org:443", false))
        assertEquals("https-proxy://example.org", QuickImport.prepare("https://example.org", true))
    }
}
