package com.kai.shadowray.updates

import java.io.EOFException
import java.io.File
import java.net.URL
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateTest {
    @get:Rule val folder = TemporaryFolder()
    private val sha = "ab".repeat(32)
    private fun item(v: String, preview: Boolean = false, draft: Boolean = false, digest: String = sha) =
        """{"tag_name":"v$v","draft":$draft,"prerelease":$preview,"body":"更新日志",
            "assets":[{"state":"uploaded","name":"ShadowRay-$v.apk","size":42,"digest":"sha256:$digest"}]}"""

    /** 不依赖发布顺序，数值比较能正确处理 0.3.10 与 0.3.9。 */
    @Test fun channelsAndVersions() {
        val feed = listOf(item("0.3.9"), item("0.3.10"), item("0.4.0-beta.2", true),
            item("0.4.0-beta.10", true), item("0.4.1", true), item("9.9.9", draft = true),
            item("0.4.2-rc.1"), item("1.0.0", digest = "invalid")).joinToString(",", "[", "]")
        val stable = ReleaseFeed.latest(feed, false)
        assertEquals("0.3.10", stable.version)
        assertEquals("0.4.2-rc.1", ReleaseFeed.latest(feed, true).version)
        assertEquals("更新日志", stable.notes)
        assertEquals("${ReleaseFeed.HISTORY}/download/v0.3.10/ShadowRay-0.3.10.apk", stable.url)
        assertTrue(stable.newerThan("0.3.9"))
        assertTrue(stable.newerThan("0.3.10-rc.2"))
        assertFalse(stable.newerThan("0.3.10"))
        assertFalse(stable.newerThan("0.4.0"))
        assertTrue(Version.parse("v1.0.0-beta.10")!! > Version.parse("1.0.0-beta.2")!!)
        assertNull(Version.parse("../../test"))
    }

    @Test fun rejectsUntrustedDownloads() {
        assertTrue(ReleaseFeed.allowed(URL("https://release-assets.githubusercontent.com/file")))
        for (bad in listOf("http://github.com/x", "https://user@github.com/x", "https://github.com:8443/x",
            "https://github.com.invalid/x", "https://example.org/x")) assertFalse(ReleaseFeed.allowed(URL(bad)))
        assertThrows(IllegalStateException::class.java) { ReleaseFeed.latest("[${item("1.0.0", digest = "x")}]", false) }
        assertThrows(IllegalStateException::class.java) {
            ReleaseFeed.latest("[${item("1.0.0").replace(".apk", "-debug.apk")}]", false)
        }
    }

    /** 模拟服务器提前断开，第二次请求使用准确的 Range 补齐剩余内容。 */
    @Test fun resumesAfterDisconnectAndChecksHash() {
        val file = folder.newFile()
        assertThrows(EOFException::class.java) {
            UpdateTransfer.write(file, 3, 200, null, "ab".byteInputStream()) {}
        }
        assertEquals("ab", file.readText())
        val info = Release("v1.0.0", "", 3,
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", false)
        assertFalse(UpdateTransfer.matches(file, info))
        UpdateTransfer.write(file, 3, 206, "bytes 2-2/3", "c".byteInputStream()) { assertEquals(3L, it) }
        assertTrue(UpdateTransfer.matches(file, info))
        file.writeText("xyz")
        assertFalse(UpdateTransfer.matches(file, info))
    }

    @Test fun badRangeCannotCorruptPartialAndFullResponseRestarts() {
        val file = folder.newFile().apply { writeText("old") }
        assertThrows(IllegalArgumentException::class.java) {
            UpdateTransfer.write(file, 5, 206, "bytes 0-4/5", "wrong".byteInputStream()) {}
        }
        assertEquals("old", file.readText())
        UpdateTransfer.write(file, 5, 200, null, "clean".byteInputStream()) {}
        assertEquals("clean", file.readText())
    }

    /** 本地有公开发行快照时，直接核对真实的资产清单和下载包，不在测试中联网。 */
    @Test fun publishedFixture() {
        val feed = File("../work/public-releases-test.json")
        val apk = File("../work/anon-ShadowRay-0.3.2.apk")
        org.junit.Assume.assumeTrue(feed.isFile && apk.isFile)
        val latest = ReleaseFeed.latest(feed.readText(), false)
        org.junit.Assume.assumeTrue(latest.version == "0.3.2")
        assertTrue(UpdateTransfer.matches(apk, latest))
    }
}
