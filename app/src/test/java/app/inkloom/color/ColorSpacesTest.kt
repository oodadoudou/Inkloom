package app.inkloom.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ColorSpacesTest {
    private val samples = listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(),
        0xFF808080.toInt(), 0xFF3366CC.toInt(), 0xFFE0B040.toInt(), 0x80123456.toInt(), 0xFF7F1FA0.toInt())

    private fun close(expected: Int, actual: Int, tolerance: Int = 1) {
        listOf(24, 16, 8, 0).forEach { shift ->
            val e = expected ushr shift and 255; val a = actual ushr shift and 255
            assertTrue("%08X vs %08X".format(expected, actual), abs(e - a) <= tolerance)
        }
    }

    @Test fun everySpaceRoundTripsSrgbColours() {
        samples.forEach { argb ->
            val alpha = ColorSpaces.alpha(argb)
            close(argb, ColorSpaces.fromHsv(ColorSpaces.toHsv(argb), alpha))
            close(argb, ColorSpaces.fromCmyk(ColorSpaces.toCmyk(argb), alpha))
            close(argb, ColorSpaces.fromLab(ColorSpaces.toLab(argb), alpha))
        }
    }

    @Test fun knownValues() {
        val red = ColorSpaces.toHsv(0xFFFF0000.toInt())
        assertEquals(Hsv(0f, 1f, 1f), red)
        assertEquals(240f, ColorSpaces.toHsv(0xFF0000FF.toInt()).hue, 1e-3f)
        assertEquals(Cmyk(0f, 0f, 0f, 1f), ColorSpaces.toCmyk(0xFF000000.toInt()))
        assertEquals(Cmyk(0f, 1f, 1f, 0f), ColorSpaces.toCmyk(0xFFFF0000.toInt()))
        // D50 white is L 100, a 0, b 0; sRGB red is about L 54.3, a 80.8, b 69.9 under D50.
        val white = ColorSpaces.toLab(0xFFFFFFFF.toInt())
        assertEquals(100f, white.lightness, .05f); assertEquals(0f, white.a, .05f); assertEquals(0f, white.b, .05f)
        val labRed = ColorSpaces.toLab(0xFFFF0000.toInt())
        assertEquals(54.29f, labRed.lightness, .3f); assertEquals(80.8f, labRed.a, .6f); assertEquals(69.9f, labRed.b, .6f)
    }

    @Test fun outOfGamutLabIsClippedNotWrapped() {
        val vivid = ColorSpaces.fromLab(Lab(50f, 127f, -128f))
        assertEquals(255, ColorSpaces.alpha(vivid))
        assertTrue(ColorSpaces.red(vivid) > 200 && ColorSpaces.blue(vivid) > 200)
    }

    @Test fun hexReadsAndWrites() {
        assertEquals("3366CC", ColorSpaces.hex(0xFF3366CC.toInt()))
        assertEquals(0xFF3366CC.toInt(), ColorSpaces.parseHex("#3366cc"))
        assertEquals(0x803366CC.toInt(), ColorSpaces.parseHex("3366CC", alpha = 0x80))
        assertEquals(0xFFFFAA00.toInt(), ColorSpaces.parseHex("fa0"))
        assertNull(ColorSpaces.parseHex("12345"))
        assertNull(ColorSpaces.parseHex("zzzzzz"))
    }
}
