package app.inkloom.color

import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.ui.ColorPickerDraft
import app.inkloom.ui.WheelShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

/** The even-lightness wheel's colours and the greyscale preview. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class EvenLightnessTest {
    private val samples = listOf(0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0xFFFFFF00, 0xFF8040A0, 0xFF123456, 0xFFEEDDCC).map(Long::toInt)

    @Test fun oklchMakesEveryColourBack() = samples.forEach { color ->
        val back = ColorSpaces.fromOkLch(ColorSpaces.toOkLch(color))
        listOf(16, 8, 0).forEach { assertTrue("%08x".format(color), abs((back ushr it and 255) - (color ushr it and 255)) <= 1) }
    }

    @Test fun knownColoursHaveTheirPublishedCoordinates() {
        val red = ColorSpaces.toOkLch(0xFFFF0000.toInt())
        assertEquals(.628f, red.lightness, .001f); assertEquals(.2577f, red.chroma, .001f); assertEquals(29.23f, red.hue, .1f)
        assertTrue("grey has no hue of its own", ColorSpaces.toOkLch(0xFF808080.toInt()).chroma < OkLch.GREY)
    }

    @Test fun theFieldHoldsOnlyColoursOfItsHueAndLightness() {
        val size = 48
        for (hue in listOf(30f, 145f, 265f)) {
            val pixels = EvenLightnessField.pixels(hue, size)
            assertEquals(0xFFFFFFFF.toInt(), pixels[0])
            assertEquals(0xFF000000.toInt(), pixels[(size - 1) * size])
            assertTrue("some of it is beyond the screen", pixels.any { it == 0 })
            assertTrue("the most colourful one reaches the right edge", (0 until size).any { pixels[it * size + size - 1] != 0 })
            for (y in 0 until size) for (x in 0 until size) pixels[y * size + x].takeIf { it != 0 }?.let {
                val lch = ColorSpaces.toOkLch(it)
                // Next to black one step of a channel is a big step of lightness.
                if (lch.lightness > .2f) assertEquals(1f - y / (size - 1f), lch.lightness, .012f)
                if (lch.chroma > .06f) assertEquals(hue, lch.hue, 4f)
            }
        }
    }

    @Test fun theRingHasOneLightness() {
        for (hue in 0 until 360 step 10) assertEquals(.72f, ColorSpaces.toOkLch(EvenLightnessField.ring(hue.toFloat())).lightness, .01f)
    }

    @Test fun turningTheHueKeepsTheLightnessAndGreyKeepsTheHue() {
        var draft = ColorPickerDraft.fromColor(0xFF9A6B5A.toInt())
        val lightness = draft.lch.lightness
        repeat(72) { draft = draft.withLch(hue = draft.lch.hue + 5f) }
        assertEquals("no drift over a full turn", lightness, draft.lch.lightness, 0f)
        val grey = draft.withLch(chroma = 0f)
        assertEquals(draft.lch.hue, grey.lch.hue, 0f)
        assertEquals(draft.lch.hue, grey.withColor(0xFF404040.toInt()).lch.hue, 0f)
        val clipped = draft.withLch(lightness = .97f, chroma = .3f)
        assertEquals(ColorSpaces.maxChroma(.97f, clipped.lch.hue), clipped.lch.chroma, 1e-5f)
        assertEquals("the other sets follow", ColorPickerDraft.fromColor(clipped.color).hue, clipped.hue, .01f)
    }

    @Test fun theShapeChosenBeforeThereWereThreeIsKept() {
        assertEquals(WheelShape.TRIANGLE, WheelShape.saved(null, triangle = true))
        assertEquals(WheelShape.SQUARE, WheelShape.saved(null, triangle = false))
        assertEquals(WheelShape.EVEN_LIGHTNESS, WheelShape.saved("EVEN_LIGHTNESS", triangle = true))
        assertEquals(WheelShape.TRIANGLE, WheelShape.EVEN_LIGHTNESS.next)
    }

    private fun grey(color: Int, mode: GreyMode = GreyMode.LIGHTNESS) = GreyScale(mode).color(color) and 255

    @Test fun greysKeepGreysAndMatchTheColoursLightness() {
        for (v in 0..255) for (mode in GreyMode.entries) assertTrue("$v", abs(grey(0xFF000000.toInt() or v * 0x10101, mode) - v) <= 1)
        samples.forEach { color ->
            val seen = ColorSpaces.toOkLch(color).lightness
            assertEquals(seen, ColorSpaces.toOkLch(0xFF000000.toInt() or grey(color) * 0x10101).lightness, .004f)
        }
        assertEquals("pure blue gives off little light", 76f, grey(0xFF0000FF.toInt(), GreyMode.LUMINANCE).toFloat(), 1f)
        assertTrue("but looks lighter than that", grey(0xFF0000FF.toInt()) > 85)
    }

    /** What the screen shows of a premultiplied pixel over an opaque colour. */
    private fun over(pixel: Int, paper: Int): Int = listOf(16, 8, 0).fold(0xFF) { out, shift ->
        (out shl 8) or ((pixel ushr shift and 255) + ((paper ushr shift and 255) * (255 - (pixel ushr 24)) + 127) / 255).coerceAtMost(255) }

    @Test fun clearPaintShowsTheGreyOfWhatItMakesWithThePaper() {
        for (paper in listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFF4EBD8.toInt())) for (alpha in listOf(20, 128, 230)) for (color in samples) {
            fun part(shift: Int) = ((color ushr shift and 255) * alpha + 127) / 255 shl shift
            val pixel = alpha shl 24 or part(16) or part(8) or part(0)
            val shown = IntArray(1) { pixel }.also { GreyScale(GreyMode.LIGHTNESS).convert(it) { paper } }.single()
            assertEquals("the paint is as clear as before", alpha, shown ushr 24)
            val seen = over(shown, GreyScale(GreyMode.LIGHTNESS).color(paper))
            assertEquals("%08x at $alpha on %08x".format(color, paper), grey(over(pixel, paper)).toFloat(), (seen and 255).toFloat(), 4f)
        }
    }

    @Test fun thePreviewConvertsOnlyWhatChangedAndNeverTheDrawing() {
        val drawing = PixelTileSurface(300, 200, 128)
        fun paint(x: Int, y: Int, color: Int) = drawing.beginWrite("dot").use { it.setPixel(x, y, color); it.commit().close() }
        paint(5, 5, 0xFFFF0000.toInt()); paint(290, 190, 0xFF00FF00.toInt())
        GreyPreviewCache(GreyMode.LIGHTNESS).use { cache ->
            val first = cache.update(drawing.snapshot(), paper = -1)
            assertEquals(grey(0xFFFF0000.toInt()), first.pixelAt(5, 5) and 255)
            assertEquals("the drawing keeps its colour", 0xFFFF0000.toInt(), drawing.pixelAt(5, 5))
            assertEquals(0, first.pixelAt(100, 100))
            val left = first.generationAt(PixelTileKey(0, 0)); val right = first.generationAt(PixelTileKey(2, 1))
            paint(6, 5, 0xFF0000FF.toInt())
            val second = cache.update(drawing.snapshot(), paper = -1)
            assertNotEquals(left, second.generationAt(PixelTileKey(0, 0)))
            assertEquals(right, second.generationAt(PixelTileKey(2, 1)))
            assertEquals(grey(0xFF0000FF.toInt()), second.pixelAt(6, 5) and 255)
        }
    }

    @Test fun theViewSwitchesAreSaved() {
        val on = app.inkloom.settings.ViewSnapSettings(greyPreview = true, greyByLuminance = true)
        val back = app.inkloom.settings.ViewSnapCodec.decode(app.inkloom.settings.ViewSnapCodec.encode(on))
        assertEquals(on, back)
        assertEquals(GreyMode.LUMINANCE, back.greyMode)
        assertEquals("off until asked for", false, app.inkloom.settings.ViewSnapCodec.decode("paper=1").greyPreview)
    }
}
