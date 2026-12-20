package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.document.ColorMixMode
import app.inkloom.document.ColorMixing
import app.inkloom.document.MixColor
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Color mixing (Blend, Running color, Smear, Color stretch, Perceptual), judged by the stroke it leaves. */
class ColorMixingTest {
    private val red = 0xffff0000.toInt()
    private val blue = 0xff0000ff.toInt()

    private fun stroke(surface: PixelTileSurface, op: PaintOp, from: Float, to: Float, transaction: Long) {
        val session = op.begin(PaintOpContext(transaction, surface.revision, "mix")) as PublishablePaintOpSession
        val samples = (0..40).map { i -> StrokeSample(i.toLong(), DocumentPoint(from + (to - from) * i / 40f, 32f), i * 8_000_000L, 1f, 0f, 0f) }
        session.apply(PaintBatch(transaction, 0L, samples, null, false))
        session.finish(PaintBatch.empty(transaction, 1L, true))
        session.publish().record.close()
    }

    /** A red band on x 10..90, then a wet stroke in blue from 20 across the empty right side. */
    private fun mixed(mix: WetMixSettings, color: Int = blue): PixelTileSurface {
        val surface = PixelTileSurface(240, 64)
        stroke(surface, DryInkPaintOp(surface, DryInkDefinition(30f, red, minimumPressureScale = 1f)), 10f, 90f, 1L)
        stroke(surface, WetPaintOp(surface, WetPaintDefinition(diameterPixels = 20f, colorArgb = color, hardness = 1f, dilution = 0f, charge = 1f,
            attack = 1f, pull = 0f, spacingRatio = .1f, mixSettings = mix)), 20f, 220f, 2L)
        return surface
    }

    private fun Int.red() = (this ushr 16) and 255
    private fun Int.blue() = this and 255
    private fun Int.alpha() = this ushr 24

    @Test fun `blend carries the red it passed through into the empty side, running color does not`() {
        val blend = mixed(WetMixSettings(mixMode = ColorMixMode.BLEND, amountOfPaint = .3f, densityOfPaint = 1f))
        val running = mixed(WetMixSettings(mixMode = ColorMixMode.RUNNING_COLOR, amountOfPaint = .3f, densityOfPaint = 1f))
        val pastBand = 110
        assertTrue("blend drags red past the band: ${Integer.toHexString(blend.pixelAt(pastBand, 32))}", blend.pixelAt(pastBand, 32).red() > 40)
        assertTrue("running color paints its own colour there: ${Integer.toHexString(running.pixelAt(pastBand, 32))}",
            running.pixelAt(pastBand, 32).red() < 20 && running.pixelAt(pastBand, 32).blue() > 200)
        assertTrue("on the band both mix the red in", running.pixelAt(60, 32).red() > 100 && running.pixelAt(60, 32).blue() > 30)
        assertTrue("blend fades back to its own colour far along", blend.pixelAt(215, 32).blue() > blend.pixelAt(pastBand, 32).blue())
    }

    @Test fun `smear with no paint only moves the red, and lays nothing where there was none`() {
        val smear = mixed(WetMixSettings(mixMode = ColorMixMode.SMEAR, amountOfPaint = 0f, densityOfPaint = 0f))
        assertTrue("red is smeared past the band", smear.pixelAt(100, 32).alpha() > 60 && smear.pixelAt(100, 32).red() > 200)
        assertTrue("no blue anywhere", (20..220).none { smear.pixelAt(it, 32).blue() > 10 })
        val empty = PixelTileSurface(240, 64)
        stroke(empty, WetPaintOp(empty, WetPaintDefinition(diameterPixels = 20f, colorArgb = blue, mixSettings = WetMixSettings(mixMode = ColorMixMode.SMEAR,
            amountOfPaint = 0f, densityOfPaint = 0f))), 20f, 220f, 3L)
        assertEquals(0, empty.pixelAt(120, 32).alpha())
    }

    @Test fun `color stretch keeps the drawing colour as it is from the stroke start`() {
        val plain = mixed(WetMixSettings(mixMode = ColorMixMode.RUNNING_COLOR, amountOfPaint = .3f))
        val stretched = mixed(WetMixSettings(mixMode = ColorMixMode.RUNNING_COLOR, amountOfPaint = .3f, colorStretch = 1f))
        assertTrue("plain mixes red in at the start", plain.pixelAt(30, 32).red() > 100)
        assertTrue("stretched paints blue there: ${Integer.toHexString(stretched.pixelAt(30, 32))}",
            stretched.pixelAt(30, 32).blue() > 200 && stretched.pixelAt(30, 32).red() < 40)
    }

    @Test fun `a blending brush that holds no paint starts with none, however long its color stretch`() {
        listOf(ColorMixMode.SMEAR, ColorMixMode.BLEND).forEach { mode ->
            val mix = WetMixSettings(mixMode = mode, amountOfPaint = 0f, densityOfPaint = 0f, colorStretch = .2f)
            assertTrue("$mode: no blue on the band", mixed(mix).let { page -> (5..220).none { page.pixelAt(it, 32).blue() > 10 } })
            val empty = PixelTileSurface(240, 64)
            stroke(empty, WetPaintOp(empty, WetPaintDefinition(diameterPixels = 20f, colorArgb = blue, mixSettings = mix)), 20f, 220f, 3L)
            assertTrue("$mode: nothing on an empty layer", (0 until 240).all { empty.pixelAt(it, 32).alpha() == 0 })
        }
    }

    @Test fun `moving a see-through colour over itself does not darken it, and opaque colours still blend`() {
        val push = WetMixSettings(mixMode = ColorMixMode.SMEAR, amountOfPaint = 0f, densityOfPaint = 0f, colorStretch = .2f)
        fun blend(surface: PixelTileSurface) = stroke(surface, WetPaintOp(surface, WetPaintDefinition(diameterPixels = 20f, colorArgb = blue, hardness = 1f,
            dilution = 0f, charge = 1f, attack = 1f, pull = 0f, spacingRatio = .1f, mixSettings = push)), 20f, 220f, 9L)
        val grey = PixelTileSurface(240, 64)
        stroke(grey, DryInkPaintOp(grey, DryInkDefinition(40f, 0xff000000.toInt(), opacity = .5f, minimumPressureScale = 1f)), 10f, 150f, 1L)
        val before = grey.pixelAt(80, 32).alpha()
        assertTrue("half see-through: $before", before in 100..150)
        blend(grey)
        assertEquals("as see-through as before", before.toFloat(), grey.pixelAt(80, 32).alpha().toFloat(), 6f)
        assertTrue("carried a little past its end: ${grey.pixelAt(172, 32).alpha()}", grey.pixelAt(172, 32).alpha() in 10..before + 6)

        val two = PixelTileSurface(240, 64)
        stroke(two, DryInkPaintOp(two, DryInkDefinition(40f, blue, minimumPressureScale = 1f)), 0f, 239f, 2L)
        stroke(two, DryInkPaintOp(two, DryInkDefinition(40f, red, minimumPressureScale = 1f)), 0f, 80f, 3L)
        blend(two)
        assertTrue("red is pulled into the blue: ${Integer.toHexString(two.pixelAt(104, 32))}", two.pixelAt(104, 32).red() > 20 && two.pixelAt(104, 32).alpha() == 255)
    }

    @Test fun `perceptual mixing gives a brighter in-between colour than standard`() {
        fun luminance(c: MixColor) = .2126f * c.r + .7152f * c.g + .0722f * c.b
        val r = MixColor(1f, 0f, 0f, 1f); val g = MixColor(0f, 1f, 0f, 1f); val b = MixColor(0f, 0f, 1f, 1f); val y = MixColor(1f, 1f, 0f, 1f)
        listOf(r to g, b to y, r to b).forEach { (from, to) ->
            val standard = ColorMixing.standardMix(from, to, .5f)
            val perceptual = ColorMixing.perceptualMix(from, to, .5f, 3)
            assertTrue("$from + $to: ${luminance(perceptual)} vs ${luminance(standard)}", luminance(perceptual) > luminance(standard))
        }
        assertEquals("the ends are the colours themselves", 1f, ColorMixing.perceptualMix(r, g, 0f, 3).r, .01f)
    }
}
