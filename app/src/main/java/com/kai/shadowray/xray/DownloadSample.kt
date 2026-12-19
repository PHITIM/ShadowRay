package com.kai.shadowray.xray

import java.io.InputStream
import java.net.SocketTimeoutException

/** 单连接下载样本，只统计响应体，不把 DNS、建连和 TLS 握手时间计入下载速度。 */
internal object DownloadSample {
    const val BYTES = 5 * 1024 * 1024
    private const val LIMIT_NS = 15_000_000_000L

    fun measure(
        input: InputStream,
        clock: () -> Long = System::nanoTime,
        checkActive: () -> Unit = {},
    ): Double {
        val buffer = ByteArray(32 * 1024)
        var received = 0
        val start = clock()
        while (received < BYTES) {
            checkActive()
            val count = input.read(buffer, 0, minOf(buffer.size, BYTES - received))
            check(count > 0) { "下载样本不完整" }
            received += count
            if (clock() - start >= LIMIT_NS) throw SocketTimeoutException()
        }
        // Mbps 采用十进制兆比特，单调时钟的单位为纳秒。
        val elapsed = clock() - start
        check(elapsed > 0)
        return received * 8_000.0 / elapsed
    }
}
