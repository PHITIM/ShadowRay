package com.kai.shadowray.rules

import java.io.*
import java.security.DigestInputStream
import java.security.MessageDigest

/** GeoIPList and GeoSiteList both contain repeated length-delimited entries with code in field 1. */
object RulePack {
    val files = mapOf("geoip.dat" to setOf("CN", "PRIVATE"), "geosite.dat" to setOf("CN"))
    const val MAX_FILE = 48 * 1024 * 1024

    fun hash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        DigestInputStream(file.inputStream(), digest).use { it.copyTo(discard) }
        return digest.digest().hex()
    }

    private val discard = object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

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
                if (keep) {
                    require(remaining > 0 && found.add(code))
                    prefix.writeTo(output)
                }
                // Read every byte, including skipped entries, for the upstream SHA-256.
                while (remaining > 0) {
                    val n = reader.read(buffer, 0, minOf(buffer.size, remaining))
                    require(n > 0)
                    if (keep) output.write(buffer, 0, n)
                    remaining -= n
                }
            }
        }
        require(found == required && digest.digest().hex() == expected)
    }
}
