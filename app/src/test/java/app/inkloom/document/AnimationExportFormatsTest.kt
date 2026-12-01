package app.inkloom.document

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream

class AnimationExportFormatsTest {
    private fun gif(loops: Int, dithering: Boolean = false, pixels: IntArray = IntArray(4) { 0xff336699.toInt() }): ByteArray =
        ByteArrayOutputStream().also { out ->
            GifEncoder(out, 2, 2, loops, dithering).apply { addFrame(pixels, 10); finish() }
        }.toByteArray()

    private fun loopBlock(bytes: ByteArray): Int? {
        val at = String(bytes, Charsets.ISO_8859_1).indexOf("NETSCAPE2.0")
        return if (at < 0) null else (bytes[at + 13].toInt() and 255) or ((bytes[at + 14].toInt() and 255) shl 8)
    }

    @Test fun gifLoopCountIsUnlimitedOnceOrSetTimes() {
        assertEquals(0, loopBlock(gif(0)))
        assertEquals(null, loopBlock(gif(1)))
        // Three plays: two repeats after the first.
        assertEquals(2, loopBlock(gif(3)))
    }

    @Test fun ditheringMixesTwoPaletteColoursForAColourBetweenThem() {
        // Black and white make the palette; a grey between them should come out as a mix of both, not one.
        val greys = IntArray(64) { i -> if (i < 2) (if (i == 0) 0xff000000.toInt() else 0xffffffff.toInt()) else 0xff808080.toInt() }
        val palette = GifPalette(listOf(0x000000, 0xffffff))
        val plain = palette.indices(greys, -1).drop(2).toSet()
        val dithered = palette.dithered(greys, 8, 8, -1).drop(2).toSet()
        assertEquals(1, plain.size)
        assertEquals(2, dithered.size)
    }

    @Test fun aStillWebpGivesItsImageChunksForAnAnimationFrame() {
        fun chunk(id: String, data: ByteArray) = id.toByteArray() + byteArrayOf(data.size.toByte(), 0, 0, 0) + data + (if (data.size % 2 == 1) byteArrayOf(0) else byteArrayOf())
        val body = chunk("VP8X", ByteArray(10)) + chunk("ALPH", byteArrayOf(1, 2, 3)) + chunk("VP8 ", byteArrayOf(4, 5)) + chunk("EXIF", byteArrayOf(9))
        val file = "RIFF".toByteArray() + byteArrayOf((body.size + 4).toByte(), 0, 0, 0) + "WEBP".toByteArray() + body
        assertArrayEquals(chunk("ALPH", byteArrayOf(1, 2, 3)) + chunk("VP8 ", byteArrayOf(4, 5)), AnimatedWebpEncoder.stillImageChunks(file))
    }

    @Test fun aBmpIsTwentyFourBitBottomUpWithPaddedRows() {
        val bmp = AnimationSequenceExport.bmp(intArrayOf(0xffff0000.toInt(), 0xff00ff00.toInt(), 0xff0000ff.toInt(), 0x00000000), 2, 2)
        assertEquals('B'.code.toByte(), bmp[0]); assertEquals(54 + 8 * 2, bmp.size)
        // The bottom row comes first: blue, then transparent shown as white.
        assertEquals(listOf(255, 0, 0, 255, 255, 255), (54 until 60).map { bmp[it].toInt() and 255 })
    }
}
