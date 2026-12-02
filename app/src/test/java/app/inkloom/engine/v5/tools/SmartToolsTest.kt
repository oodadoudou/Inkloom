package app.inkloom.engine.v5.tools

import app.inkloom.document.RemoveTones
import app.inkloom.document.SmartSmoothing
import app.inkloom.document.SmoothingIntensity
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class SmartToolsTest {
    private fun surface(size: Int = 256, paint: (Int, Int) -> Int): PixelTileSurface = PixelTileSurface(size, size).also { s ->
        val pixels = IntArray(size * size) { i -> paint(i % size, i / size) }
        s.beginWrite("fixture").run { replacePremultipliedPixels(PixelRect(0, 0, size, size), pixels); commit().close() }
    }
    private val disc = surface { x, y -> if (hypot(x - 128f, y - 128f) < 100f) 0xFFE0C090.toInt() else 0 }

    @Test fun aBallLightShadesTheSideAwayFromIt() {
        fun shadeAt(lightX: Float, x: Int) = ShadingAssist.render(disc.snapshot(), null,
            ShadingSettings(ballLight = true, lightX = lightX, lightY = .5f, elevation = .3f, softness = .1f))[128 * 256 + x] ushr 24
        assertTrue(shadeAt(0f, 215) > shadeAt(0f, 45))
        assertTrue(shadeAt(1f, 45) > shadeAt(1f, 215))
    }

    @Test fun celLevelsEachGetALayerAndLayerColorShadesWithTheColourBeneath() {
        val levels = listOf(CelLevel(.2f, 0xFF404060.toInt()), CelLevel(.7f, 0xFF202030.toInt(), "LINEAR_BURN"))
        val layers = ShadingAssist.layers(disc.snapshot(), null, ShadingSettings(cel = true, celLevels = levels, angleDegrees = 180f, elevation = .3f))
        assertEquals(listOf("MULTIPLY", "LINEAR_BURN"), layers.map { it.second })
        val tinted = ShadingAssist.render(disc.snapshot(), null, ShadingSettings(useLayerColor = true, angleDegrees = 180f, elevation = .3f, softness = .1f))
        val p = tinted[128 * 256 + 215]
        assertTrue("a warm base gives a warm shadow", (p ushr 16 and 255) > (p and 255))
    }

    @Test fun removeTonesDeletesDotsButKeepsTheLines() {
        val w = 120; val h = 60
        // A halftone (2 px dots every 4 px) beside a solid 6 px line, on white.
        val pixels = IntArray(w * h) { i -> val x = i % w; val y = i / w
            when { x in 100..105 -> 0xFF000000.toInt(); x < 90 && x % 4 < 2 && y % 4 < 2 -> 0xFF000000.toInt(); else -> -1 } }
        val deleted = RemoveTones.apply(pixels, w, h, grayscale = false)
        assertEquals("a dot is gone", -1, deleted[10 * w + 8])
        assertEquals("the line stays", 0xFF000000.toInt(), deleted[30 * w + 102])
        val gray = RemoveTones.apply(pixels, w, h, grayscale = true)
        val level = gray[30 * w + 40] and 255
        assertTrue("the tone turns to the grey it stood for (25 % ink)", level in 150..230)
        assertEquals("the line stays black", 0xFF000000.toInt(), gray[30 * w + 102])
        val plain = IntArray(w * h) { i -> if (i % w in 100..105) 0xFF000000.toInt() else -1 }
        assertTrue("art without tones is left alone", RemoveTones.apply(plain, w, h, grayscale = true) === plain)
    }

    @Test fun smartSmoothingKeepsTheLayerSizeAndRemovesSpecks() {
        val speck = surface(64) { x, y -> if (x == 30 && y == 30) 0xFF000000.toInt() else 0 }
        assertEquals(0, SmartSmoothing.median(speck.snapshot()).pixelAt(30, 30) ushr 24)
        val smoothed = SmartSmoothing.apply(disc.snapshot(), SmoothingIntensity.MEDIUM, removeNoise = false, enlarger = null)
        assertEquals(256, smoothed.logicalWidth); assertEquals(256, smoothed.logicalHeight)
        assertTrue(smoothed.snapshot().pixelAt(128, 128) ushr 24 > 200)
    }
}
