package com.kai.shadowray

import com.kai.shadowray.xray.DownloadSample
import java.io.ByteArrayInputStream
import java.net.SocketTimeoutException
import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DownloadSampleTest {
    /** 5 MiB 用时两秒应为 20.97152 Mbps，多余内容必须留在输入流中。 */
    @Test fun rateAndBudget() {
        val input = ByteArrayInputStream(ByteArray(DownloadSample.BYTES + 1))
        val rate = DownloadSample.measure(input, clock = {
            if (input.available() == 1) 2_000_000_000L else 0L
        })
        assertEquals(20.97152, rate, 0.00001)
        assertEquals(1, input.available())
    }

    @Test fun shortResponseDoesNotProduceSpeed() {
        assertThrows(IllegalStateException::class.java) {
            DownloadSample.measure(ByteArrayInputStream(ByteArray(100)))
        }
    }

    @Test fun timeoutStopsReading() {
        val input = ByteArrayInputStream(ByteArray(65536))
        var time = 0L
        assertThrows(SocketTimeoutException::class.java) {
            DownloadSample.measure(input, clock = { time += 16_000_000_000L; time })
        }
        assertEquals(32768, input.available())
    }

    @Test fun cancelledBeforeRead() {
        val input = ByteArrayInputStream(ByteArray(10))
        assertThrows(CancellationException::class.java) {
            DownloadSample.measure(input) { throw CancellationException() }
        }
        assertEquals(10, input.available())
    }
}
