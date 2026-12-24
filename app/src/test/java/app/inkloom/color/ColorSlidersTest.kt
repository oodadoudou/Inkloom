package app.inkloom.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorSlidersTest {
    private val blue = 0xFF3366CC.toInt()

    @Test fun everySetShowsTheColourAndMakesItBack() {
        ColorSliderMode.entries.forEach { mode ->
            val values = ColorSliders.values(mode, blue)
            assertEquals(mode.name, ColorSliders.channels(mode).size, values.size)
            values.forEachIndexed { i, v -> assertTrue("$mode $i", v in ColorSliders.channels(mode)[i].range) }
            val back = ColorSliders.color(mode, values)
            listOf(16, 8, 0).forEach { shift -> assertTrue(mode.name, kotlin.math.abs((back ushr shift and 255) - (blue ushr shift and 255)) <= 1) }
        }
    }

    @Test fun turningTheLchHueKeepsTheLightness() {
        val values = ColorSliders.values(ColorSliderMode.LCH, 0xFF9A6B5A.toInt())
        for (hue in 0..350 step 10) {
            val turned = ColorSliders.color(ColorSliderMode.LCH, ColorSliders.with(ColorSliderMode.LCH, values, 2, hue.toFloat()))
            assertEquals("hue $hue", values[0], ColorSpaces.toOkLch(turned).lightness * 100f, .6f)
        }
    }

    @Test fun moveOneSliderChangesOnlyItsChannel() {
        val values = ColorSliders.values(ColorSliderMode.RGB, blue)
        val moved = ColorSliders.color(ColorSliderMode.RGB, ColorSliders.with(ColorSliderMode.RGB, values, 0, 300f))
        assertEquals("clamped to the slider's range", 0xFFFF66CC.toInt(), moved)
    }

    @Test fun tracksRunFromTheChannelsLowToHighEnd() {
        val values = ColorSliders.values(ColorSliderMode.RGB, blue)
        val track = ColorSliders.track(ColorSliderMode.RGB, values, 1)
        assertEquals(ColorSliders.TRACK_STOPS, track.size)
        assertEquals(0xFF3300CC.toInt(), track.first()); assertEquals(0xFF33FFCC.toInt(), track.last())
        val black = ColorSliders.track(ColorSliderMode.CMYK, ColorSliders.values(ColorSliderMode.CMYK, blue), 3)
        assertEquals("full black ink is black", 0xFF000000.toInt(), black.last())
    }

    @Test fun syncedKeepsIntentWhileTheColourMatches() {
        val grey = 0xFF808080.toInt()
        val hueOnGrey = listOf(200f, 0f, ColorSliders.values(ColorSliderMode.HSV, grey)[2])
        assertEquals("a hue on grey survives", hueOnGrey, ColorSliders.synced(ColorSliderMode.HSV, hueOnGrey, grey))
        val other = ColorSliders.synced(ColorSliderMode.HSV, hueOnGrey, blue)
        assertNotEquals(hueOnGrey, other)
        assertEquals(ColorSliders.values(ColorSliderMode.HSV, blue), other)
    }
}
