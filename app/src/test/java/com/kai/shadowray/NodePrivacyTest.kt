package com.kai.shadowray

import org.junit.Assert.assertEquals
import org.junit.Test

/** 检查 IPv4、IPv6 和混合地址，同时确认节点备注和时间不会被误遮盖。 */
class NodePrivacyTest {
    @Test fun masksOnlyAddressInLabel() {
        assertEquals("***.***.***.***", maskNodeIp("192.0.2.10"))
        assertEquals("香港 ***.***.***.***:443", maskNodeIp("香港 198.51.100.2:443"))
        assertEquals("[****:****]:443", maskNodeIp("[2001:db8::2]:443"))
        assertEquals("****:****", maskNodeIp("2001:db8:0:0:0:0:1:2"))
        assertEquals("****:****", maskNodeIp("::ffff:192.0.2.4"))
        assertEquals("香港 01 example.com 12:01:00", maskNodeIp("香港 01 example.com 12:01:00"))
    }
}
