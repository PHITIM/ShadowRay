package com.kai.shadowray.updates

import com.kai.shadowray.rules.RulePack
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal object UpdateTransfer {
    /** 手动处理跳转，在每一跳保留 Range，避免下载链接过期后依赖旧的临时地址。 */
    private fun <T> request(address: String, offset: Long = 0, read: (HttpsURLConnection) -> T): T {
        var url = URL(address)
        repeat(5) {
            require(ReleaseFeed.allowed(url))
            val conn = url.openConnection() as HttpsURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                conn.setRequestProperty("User-Agent", "ShadowRay-Android")
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0) conn.setRequestProperty("Range", "bytes=$offset-")
                when (conn.responseCode) {
                    301, 302, 303, 307, 308 -> url = URL(url, requireNotNull(conn.getHeaderField("Location")))
                    200, 206 -> return read(conn)
                    else -> throw IOException("HTTP ${conn.responseCode}")
                }
            } finally { conn.disconnect() }
        }
        throw IOException("重定向过多")
    }

    fun latest(beta: Boolean) = request(ReleaseFeed.API) { conn ->
        require(conn.responseCode == 200)
        val bytes = ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val buffer = ByteArray(16384)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(bytes.size() + n <= 2 * 1024 * 1024)
                bytes.write(buffer, 0, n)
            }
        }
        ReleaseFeed.latest(bytes.toString("UTF-8"), beta)
    }

    fun download(info: Release, part: File, progress: (Long) -> Unit) {
        require(info.valid)
        if (part.length() > info.size) check(part.delete())
        val offset = part.length()
        progress(offset)
        if (offset < info.size) request(info.url, offset) { conn ->
            conn.inputStream.use { body ->
                write(part, info.size, conn.responseCode, conn.getHeaderField("Content-Range"), body, progress)
            }
        }
        if (!matches(part, info)) {
            part.delete()
            error("下载校验失败")
        }
    }

    /** 服务器返回完整内容时重写文件，只有精确匹配断点的响应才能追加。 */
    fun write(part: File, total: Long, status: Int, range: String?, body: InputStream, progress: (Long) -> Unit) {
        val append = status == 206
        var received = if (append) part.length() else 0L
        require(status == 200 || (append && range == "bytes $received-${total - 1}/$total"))
        val buffer = ByteArray(64 * 1024)
        java.io.FileOutputStream(part, append).use { file ->
            while (received < total) {
                val count = body.read(buffer, 0, minOf(buffer.size.toLong(), total - received).toInt())
                if (count <= 0) throw EOFException()
                file.write(buffer, 0, count)
                received += count
                progress(received)
            }
            file.fd.sync()
        }
    }

    fun matches(file: File, info: Release) = info.valid && file.isFile &&
        file.length() == info.size && RulePack.hash(file) == info.sha
}
