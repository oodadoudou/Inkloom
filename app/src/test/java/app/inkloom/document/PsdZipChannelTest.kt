package app.inkloom.document

import java.util.zip.Deflater
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class PsdZipChannelTest {
    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(); deflater.setInput(bytes); deflater.finish()
        val out = ByteArray(bytes.size + 64); val n = deflater.deflate(out); deflater.end()
        return out.copyOf(n)
    }

    private val channel = byteArrayOf(10, 20, 30, 40, 5, 5, 5, (250).toByte())

    @Test fun zipChannelsInflate() {
        assertArrayEquals(channel, PsdRasterCodec.inflateChannel(deflate(channel), 4, 2, predicted = false))
    }

    @Test fun predictedChannelsAddEachByteToTheOneBeforeInItsRow() {
        // Row deltas: each row starts fresh.
        val deltas = byteArrayOf(10, 10, 10, 10, 5, 0, 0, (245).toByte())
        assertArrayEquals(channel, PsdRasterCodec.inflateChannel(deflate(deltas), 4, 2, predicted = true))
    }

    @Test fun truncatedChannelsFail() {
        assertThrows(IllegalArgumentException::class.java) { PsdRasterCodec.inflateChannel(deflate(channel).copyOf(4), 4, 2, predicted = false) }
    }
}
