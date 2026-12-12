package com.kai.shadowray.data

import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Test

class SubscriptionParserTest {
    private val link = "vless://00000000-0000-0000-0000-000000000001@example.com:443?security=tls#Tokyo"
    @Test fun filtersDuplicatesAndComments() {
        assertEquals(listOf(link), SubscriptionParser.links("# note\n$link\n$link\nhttp://example.com"))
    }
    @Test fun decodesSubscription() {
        assertEquals(listOf(link), SubscriptionParser.links(Base64.getUrlEncoder().withoutPadding().encodeToString(link.toByteArray())))
    }
    @Test(expected = IllegalArgumentException::class) fun rejectsInvalidInput() {
        SubscriptionParser.links("bad input !")
    }
}
