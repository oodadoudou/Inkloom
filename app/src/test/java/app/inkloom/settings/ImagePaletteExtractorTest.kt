package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImagePaletteExtractorTest {
    @Test fun extractsDominantOpaqueColorsAndIgnoresTransparentPixels() {
        val pixels = IntArray(1_000) { index ->
            when {
                index < 600 -> 0xffff2020.toInt()
                index < 900 -> 0xff2050ff.toInt()
                else -> 0x0000ff00
            }
        }
        val colors = ImagePaletteExtractor.extract(pixels, 4)
        assertEquals(2, colors.size)
        assertNear(0xffff2020.toInt(), colors[0])
        assertNear(0xff2050ff.toInt(), colors[1])
    }

    @Test fun outputIsDeterministicAndBounded() {
        val pixels = IntArray(80_000) { index ->
            val channel = index % 256
            0xff000000.toInt() or (channel shl 16) or ((255 - channel) shl 8) or (channel / 2)
        }
        val first = ImagePaletteExtractor.extract(pixels, 8)
        val second = ImagePaletteExtractor.extract(pixels, 8)
        assertEquals(first, second)
        assertTrue(first.size in 2..8)
    }

    private fun assertNear(expected: Int, actual: Int) {
        fun channel(color: Int, shift: Int) = color ushr shift and 0xff
        assertTrue(kotlin.math.abs(channel(expected, 16) - channel(actual, 16)) <= 8)
        assertTrue(kotlin.math.abs(channel(expected, 8) - channel(actual, 8)) <= 8)
        assertTrue(kotlin.math.abs(channel(expected, 0) - channel(actual, 0)) <= 8)
    }

    @Test fun aSmallVividAccentIsFoundAmongManyGreys() {
        val pixels = IntArray(20_000) { index ->
            if (index % 100 == 0) 0xffd02090.toInt() else { val v = 40 + index * 7 % 180; (0xff shl 24) or (v shl 16) or (v shl 8) or v }
        }
        val colors = ImagePaletteExtractor.extract(pixels, 5)
        assertTrue("the accent has its own swatch", colors.any { (it ushr 16 and 255) > 180 && (it ushr 8 and 255) < 60 })
    }

    @Test fun plainAndNearlyBlackImagesStillGiveAPalette() {
        assertEquals(listOf(0xff000000.toInt()), ImagePaletteExtractor.extract(IntArray(500) { 0xff000000.toInt() }, 8))
        assertTrue(ImagePaletteExtractor.extract(IntArray(500) { 0xff000000.toInt() or (it % 12) }, 8).isNotEmpty())
    }
}
