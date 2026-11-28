package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * BMP and WebP read back by Android's decoder (Skia, native graphics); Targa, which Android does
 * not decode, checked byte by byte against the Truevision layout.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FlatImageWritersTest {
    private val width = 37; private val height = 23
    /** Unpremultiplied ARGB with varied colour and alpha. */
    private fun pixel(x: Int, y: Int, alpha: Boolean = true): Int =
        ((if (alpha) (x * 7 + y * 3) % 256 else 255) shl 24) or ((x * 6) % 256 shl 16) or ((y * 11) % 256 shl 8) or ((x + y) * 5 % 256)
    private fun rows(alpha: Boolean = true): (Int, IntArray) -> Unit = { y, row -> for (x in row.indices) row[x] = pixel(x, y, alpha) }

    @Test fun bmpReadsBackInAndroidsDecoder() {
        val out = ByteArrayOutputStream()
        FlatImageWriters.writeBmp(out, width, height, 300f, rows(alpha = false))
        val image = requireNotNull(BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size()))
        assertEquals(width, image.width); assertEquals(height, image.height)
        for (y in 0 until height) for (x in 0 until width) assertEquals(pixel(x, y, false), image.getPixel(x, y))
        val perMetre = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).getInt(38)
        assertEquals(11811, perMetre) // 300 dpi
    }

    @Test fun targaFollowsTheTruevisionLayout() {
        listOf(true, false).forEach { alpha ->
            val bytes = ByteArrayOutputStream().also { FlatImageWriters.writeTarga(it, width, height, alpha, rows(alpha)) }.toByteArray()
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(2, bytes[2].toInt()); assertEquals(width, data.getShort(12).toInt()); assertEquals(height, data.getShort(14).toInt())
            val depth = if (alpha) 4 else 3
            assertEquals(depth * 8, bytes[16].toInt())
            assertEquals(0x20 or if (alpha) 8 else 0, bytes[17].toInt()) // top-left origin, alpha bits
            for (y in 0 until height) for (x in 0 until width) {
                val i = 18 + (y * width + x) * depth
                val read = (if (alpha) (bytes[i + 3].toInt() and 255) shl 24 else 0xFF shl 24) or
                    ((bytes[i + 2].toInt() and 255) shl 16) or ((bytes[i + 1].toInt() and 255) shl 8) or (bytes[i].toInt() and 255)
                assertEquals(pixel(x, y, alpha), read)
            }
            assertEquals("TRUEVISION-XFILE.", String(bytes, bytes.size - 18, 17, Charsets.US_ASCII))
        }
    }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until height) for (x in 0 until width) setPixel(x, y, pixel(x, y, alpha = false))
    }

    @Test fun webpAtFullQualityIsLosslessAndLowerQualityIsSmaller() {
        val source = bitmap()
        val lossless = ByteArrayOutputStream().also { FlatImageWriters.writeWebp(source, 100, it) }.toByteArray()
        assertEquals("RIFF", String(lossless, 0, 4, Charsets.US_ASCII)); assertEquals("WEBP", String(lossless, 8, 4, Charsets.US_ASCII))
        val decoded = requireNotNull(BitmapFactory.decodeByteArray(lossless, 0, lossless.size))
        for (y in 0 until height) for (x in 0 until width) assertEquals(pixel(x, y, false), decoded.getPixel(x, y))
        val lossy = ByteArrayOutputStream().also { FlatImageWriters.writeWebp(source, 20, it) }.toByteArray()
        val read = requireNotNull(BitmapFactory.decodeByteArray(lossy, 0, lossy.size))
        assertEquals(width, read.width); assertEquals(height, read.height)
        assertTrue(lossy.size < lossless.size)
    }
}
