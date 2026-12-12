package com.kai.shadowray.rules

import org.junit.*
import org.junit.rules.TemporaryFolder
import java.io.File

class RulePackTest {
    @get:Rule val tmp = TemporaryFolder()

    /** 本地有完整发行文件时，验证提取结果与安装包内置版本逐字节一致。 */
    @Test fun extractRelease() {
        val digests = mapOf(
            "geoip.dat" to "51f2d65dc6427334235b09e1477963c087241d25f0c16bbf9da744d1f4b51013",
            "geosite.dat" to "593c8b7bc379ca8eebf068fb5b2abebe18a5e5e5283ab118e1a077e77d05f6b0"
        )
        for ((name, hash) in digests) {
            val source = File("../work", name)
            Assume.assumeTrue(source.isFile)
            val destination = tmp.newFile(name)
            source.inputStream().use { RulePack.extract(it, destination, hash) }
            Assert.assertEquals(RulePack.hash(File("src/main/assets", name)), RulePack.hash(destination))
        }
    }

    /** 使用小型模拟条目验证摘要错误、缺失分组和异常输入的处理。 */
    @Test fun rejectsWrongHashMissingGroupAndTruncation() {
        val file = tmp.newFile("geosite.dat")
        val input = byteArrayOf(10, 6, 10, 2, 67, 78, 18, 0)
        fun hash(data: ByteArray): String {
            val f = tmp.newFile()
            f.writeBytes(data)
            return RulePack.hash(f)
        }
        RulePack.extract(input.inputStream(), file, hash(input))
        Assert.assertTrue(runCatching { RulePack.extract(input.inputStream(), file, "bad") }.isFailure)
        for (bad in listOf(input.copyOf(6), input.copyOf().apply { this[5]=65 })) {
            Assert.assertTrue(runCatching { RulePack.extract(bad.inputStream(), file, hash(bad)) }.isFailure)
        }
    }
}
