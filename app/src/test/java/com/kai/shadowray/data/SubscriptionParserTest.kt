package com.kai.shadowray.data

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionParserTest {
    private val link = "vless://00000000-0000-0000-0000-000000000001@example.com:443?security=tls#Tokyo"
    /** 重复链接只保留一条，普通网页和注释行不作为节点导入。 */
    @Test fun filtersDuplicatesAndComments() {
        assertEquals(listOf(link), SubscriptionParser.links("# note\n$link\n$link\nhttp://example.com"))
    }
    /** 兼容未补齐等号的 URL 安全 Base64 订阅。 */
    @Test fun decodesSubscription() {
        assertEquals(listOf(link), SubscriptionParser.links(Base64.getUrlEncoder().withoutPadding().encodeToString(link.toByteArray())))
    }
    /** 损坏输入应明确失败，避免返回空列表掩盖问题。 */
    @Test(expected = IllegalArgumentException::class) fun rejectsInvalidInput() {
        SubscriptionParser.links("bad input !")
    }
}
