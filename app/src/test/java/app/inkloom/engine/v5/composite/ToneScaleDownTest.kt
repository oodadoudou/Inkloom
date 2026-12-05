package app.inkloom.engine.v5.composite

import app.inkloom.document.LayerToneEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's How to scale down screentones > Show gray: tones read as flat grey, with no dot pattern left to cause moiré. */
class ToneScaleDownTest {
    private val gray50 = (255 shl 24) or (128 shl 16) or (128 shl 8) or 128

    @Test fun theToneEffectShowsItsDensityAsAnEvenGrey() {
        val pixels = IntArray(64 * 64) { gray50 }
        val effects = PixelLayerEffects(tone = LayerToneEffect(linesPerInch = 30f), dpi = 300f)
        val dots = LayerEffectPixels.apply(pixels, 64, 64, 0, 0, effects).map { it ushr 24 }.toSet()
        val gray = LayerEffectPixels.apply(pixels, 64, 64, 0, 0, effects.copy(toneGray = true)).map { it ushr 24 }.toSet()
        assertTrue("Show Tone keeps the dots", dots.size > 2)
        assertEquals("Show gray is one even value", 1, gray.size)
        assertTrue("about half covered", gray.single() in 110..145)
    }

    @Test fun aToneLayersOwnDotsAverageToTheirGrey() {
        // A 4-pixel checker of opaque black dots, as a tone layer at 50 %.
        val size = 48
        val pixels = IntArray(size * size) { val x = it % size; val y = it / size; if ((x / 2 + y / 2) % 2 == 0) 0xFF000000.toInt() else 0 }
        val shown = LayerEffectPixels.apply(pixels, size, size, 0, 0, PixelLayerEffects(grayCellPx = 8f))
        val inner = (8 until 40).flatMap { y -> (8 until 40).map { x -> shown[y * size + x] ushr 24 } }
        assertTrue("no dot pattern left inside: ${inner.min()}..${inner.max()}", inner.max() - inner.min() <= 40)
        assertTrue("half covered", inner.average() in 100.0..155.0)
    }
}
