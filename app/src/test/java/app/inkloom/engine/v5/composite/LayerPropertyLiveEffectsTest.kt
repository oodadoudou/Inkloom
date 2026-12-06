package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerBorderEffect
import app.inkloom.document.LayerExpressionColor
import app.inkloom.document.LayerExpressionMode
import app.inkloom.document.LayerToneEffect
import app.inkloom.document.ToneDensitySource
import app.inkloom.document.TonePosterize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The CSP Layer property settings as they show: tone density, reflect opacity, posterization, edge and watercolour options. */
class LayerPropertyLiveEffectsTest {
    private val size = 60

    private fun tone(color: Int, tone: LayerToneEffect): IntArray =
        LayerEffectPixels.apply(IntArray(size * size) { color }, size, size, 0, 0, PixelLayerEffects(tone = tone, dpi = 600f))

    /** Share of black ink over the region: alpha minus the white part, premultiplied. */
    private fun ink(pixels: IntArray) = pixels.sumOf { ((it ushr 24) - (it and 255)).toDouble() } / (255.0 * pixels.size)

    @Test fun imageColorPutsDotsOnWhiteAndImageBrightnessLeavesTheGapsClear() {
        val gray = 0xFF808080.toInt()
        val colour = tone(gray, LayerToneEffect.STANDARD)
        assertTrue("gaps are white, nothing clear", colour.all { it ushr 24 == 255 })
        assertTrue(colour.any { it == -1 })
        val brightness = tone(gray, LayerToneEffect.STANDARD.copy(density = ToneDensitySource.IMAGE_BRIGHTNESS))
        assertTrue("gaps are clear", brightness.any { it == 0 })
        assertTrue(brightness.all { it and 0xFFFFFF == 0 })
        assertEquals(ink(colour), ink(brightness), .01)
    }

    @Test fun reflectLayerOpacityShrinksTheDotsInsteadOfFadingThem() {
        val halfBlack = 0x80000000.toInt()
        val reflected = tone(halfBlack, LayerToneEffect.STANDARD.copy(density = ToneDensitySource.IMAGE_BRIGHTNESS))
        assertEquals(.5, ink(reflected), .04)
        assertTrue("most dot pixels are solid", reflected.count { it ushr 24 == 255 } > size * size / 3)
        val faded = tone(halfBlack, LayerToneEffect.STANDARD.copy(density = ToneDensitySource.IMAGE_BRIGHTNESS, reflectOpacity = false))
        assertTrue("black at full size, half opaque", faded.all { it ushr 24 in 127..129 })
    }

    @Test fun posterizationGivesEachBrightnessBandItsDensity() {
        val bands = TonePosterize()
        assertEquals(.5f, bands.density(1f - 40 / 255f), 1e-4f)
        assertEquals(.3f, bands.density(1f - 100 / 255f), 1e-4f)
        assertEquals(0f, bands.density(1f - 200 / 255f), 1e-4f)
        val posterized = LayerToneEffect.STANDARD.copy(density = ToneDensitySource.IMAGE_BRIGHTNESS, posterize = bands)
        assertEquals(.5, ink(tone(0xFF000000.toInt(), posterized)), .04)
        assertEquals(.3, ink(tone(0xFF646464.toInt(), posterized)), .04)
        assertEquals(0.0, ink(tone(0xFFC8C8C8.toInt(), posterized)), 1e-6)
    }

    @Test fun edgeWithoutAntiAliasingHasOnlySolidPixels() {
        val dot = IntArray(size * size).also { it[30 * size + 30] = 0xFF000000.toInt() }
        val hard = LayerEffectPixels.apply(dot, size, size, 0, 0, PixelLayerEffects(border = LayerBorderEffect.Edge(3.3f, 0xFFFF0000, antiAlias = false)))
        assertTrue(hard.all { it ushr 24 == 0 || it ushr 24 == 255 })
        val soft = LayerEffectPixels.apply(dot, size, size, 0, 0, PixelLayerEffects(border = LayerBorderEffect.Edge(3.3f, 0xFFFF0000)))
        assertTrue(soft.any { (it ushr 24) in 1..254 })
    }

    @Test fun watercolorBlurWidthCarriesTheRimFurtherIn() {
        val filled = IntArray(size * size) { val x = it % size; val y = it / size; if (x in 5 until 55 && y in 5 until 55) 0xFF8080FF.toInt() else 0 }
        fun alphaAt(border: LayerBorderEffect.Watercolor, x: Int) =
            LayerEffectPixels.apply(filled, size, size, 0, 0, PixelLayerEffects(border = border))[30 * size + x] ushr 24
        val sharp = LayerBorderEffect.Watercolor.STANDARD.copy(blurPx = 0f)
        val blurred = LayerBorderEffect.Watercolor.STANDARD
        assertEquals("past the range the inside keeps the opacity", 128, alphaAt(sharp, 5 + 7))
        assertTrue("blur spreads the rim past the range", alphaAt(blurred, 5 + 7) > 128)
    }

    @Test fun displayDecreaseColorShowsGrayWithoutChangingThePixels() {
        val red = IntArray(4) { 0xFFFF0000.toInt() }
        val shown = LayerEffectPixels.apply(red, 2, 2, 0, 0, PixelLayerEffects(decrease = LayerExpressionColor(LayerExpressionMode.GRAY)))
        assertEquals(shown[0] ushr 16 and 255, shown[0] and 255)
        assertEquals(0xFFFF0000.toInt(), red[0])
    }

    @Test fun monochromeWithoutReflectOpacityKeepsEachPixelsOpacity() {
        val mono = LayerExpressionColor(LayerExpressionMode.MONOCHROME, threshold = .5f, reflectOpacity = false)
        assertEquals(0x40000000, LayerEffectPixels.expression(0x40000000, mono))
        assertEquals(0x40404040, LayerEffectPixels.expression(0x40404040, mono))
    }
}
