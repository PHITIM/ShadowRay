package com.kai.shadowray.rules

import java.io.*
import java.security.DigestInputStream
import java.security.MessageDigest

/** GeoIP 和 GeoSite 均由长度前缀条目组成，每个条目的第一个字段存放分组代码。 */
object RulePack {
    val files = mapOf("geoip.dat" to setOf("CN", "PRIVATE"), "geosite.dat" to setOf("CN"))
    const val MAX_FILE = 48 * 1024 * 1024

    /** 流式计算文件摘要，避免把完整规则库加载进内存。 */
    fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(file.inputStream(), digest).use { it.copyTo(discard) }
        return digest.digest().hex()
    }

    // 只需要摘要时丢弃输出内容。
    private val discard = object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    /** 按每字节七位读取变长整数，同时保留原始编码供输出复用。 */
    private fun InputStream.length(prefix: OutputStream): Int {
        var value = 0
        for (shift in 0..21 step 7) {
            val b = read()
            require(b >= 0)
            prefix.write(b)
            value = value or ((b and 127) shl shift)
            if (b < 128) return value
        }
        error("Oversized field")
    }

    /** 从上游完整文件提取需要的分组，校验通过后才能发布。 */
    fun extract(source: InputStream, destination: File, expected: String) {
        val required = files.getValue(destination.name)
        val found = mutableSetOf<String>()
        val digest = MessageDigest.getInstance("SHA-256")
        val reader = DigestInputStream(source, digest).buffered(65536)
        val buffer = ByteArray(32768)
        var total = 0
        destination.outputStream().buffered().use { output ->
            while (true) {
                val tag = reader.read()
                if (tag < 0) break
                require(tag == 10)
                // 缓存条目头部，读出分组代码之后才能决定是否保留。
                val prefix = ByteArrayOutputStream()
                prefix.write(tag)
                val size = reader.length(prefix)
                total += prefix.size() + size
                require(total <= MAX_FILE && size in 4..MAX_FILE)
                val header = prefix.size()
                require(reader.read() == 10)
                prefix.write(10)
                val codeSize = reader.length(prefix)
                require(codeSize in 1..256)
                val codeBytes = ByteArray(codeSize)
                DataInputStream(reader).readFully(codeBytes)
                prefix.write(codeBytes)
                val code = String(codeBytes, Charsets.UTF_8).uppercase()
                val keep = code in required
                var remaining = size - (prefix.size() - header)
                require(remaining >= 0)
                // 所需分组必须有内容且只能出现一次。
                if (keep) {
                    require(remaining > 0 && found.add(code))
                    prefix.writeTo(output)
                }
                // 未选中的条目也要读完，才能验证上游完整文件的 SHA-256。
                while (remaining > 0) {
                    val n = reader.read(buffer, 0, minOf(buffer.size, remaining))
                    require(n > 0)
                    if (keep) output.write(buffer, 0, n)
                    remaining -= n
                }
            }
        }
        // 同时检查分组完整性和来源文件摘要，防止规则缺失或损坏。
        require(found == required && digest.digest().hex() == expected)
    }
}
