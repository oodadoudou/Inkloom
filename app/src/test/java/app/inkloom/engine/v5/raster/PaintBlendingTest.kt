package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.document.ColorMixMode
import app.inkloom.document.MixColor
import app.inkloom.document.PaintBlending
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Paint blend (Blending, Water, Persistence, Keep opacity), by its formulas and by the stroke it leaves. */
class PaintBlendingTest {
    private val red = 0xffff0000.toInt()
    private val blue = 0xff0000ff.toInt()
    private val redColor = MixColor(1f, 0f, 0f, 1f)
    private val blueColor = MixColor(0f, 0f, 1f, 1f)

    private fun stroke(surface: PixelTileSurface, op: PaintOp, from: Float, to: Float, transaction: Long, pressure: Float = 1f) {
        val session = op.begin(PaintOpContext(transaction, surface.revision, "blend")) as PublishablePaintOpSession
        val samples = (0..40).map { i -> StrokeSample(i.toLong(), DocumentPoint(from + (to - from) * i / 40f, 32f), i * 8_000_000L, pressure, 0f, 0f) }
        session.apply(PaintBatch(transaction, 0L, samples, null, false))
        session.finish(PaintBatch.empty(transaction, 1L, true))
        session.publish().record.close()
    }

    /** A red band on x 10..90, then a blue paint-blend stroke from 20 across the empty right side. */
    private fun blended(mix: WetMixSettings, pressure: Float = 1f): PixelTileSurface {
        val surface = PixelTileSurface(240, 64)
        stroke(surface, DryInkPaintOp(surface, DryInkDefinition(30f, red, minimumPressureScale = 1f)), 10f, 90f, 1L)
        stroke(surface, WetPaintOp(surface, WetPaintDefinition(diameterPixels = 20f, colorArgb = blue, hardness = 1f, dilution = 0f, charge = 1f,
            attack = 1f, pull = 0f, spacingRatio = .1f, mixSettings = mix.copy(mixMode = ColorMixMode.PAINT_BLEND))), 20f, 220f, 2L, pressure)
        return surface
    }

    private fun Int.red() = (this ushr 16) and 255
    private fun Int.blue() = this and 255
    private fun Int.alpha() = this ushr 24

    @Test fun `no blending and no water lays the drawing colour as it is`() {
        val paint = PaintBlending.paint(blueColor, redColor, 0f, 0f)
        assertEquals(1f, paint.b, 1e-4f); assertEquals(0f, paint.r, 1e-4f); assertEquals(1f, paint.a, 1e-4f)
        val surface = blended(WetMixSettings())
        assertTrue("blue over the band: ${Integer.toHexString(surface.pixelAt(60, 32))}", surface.pixelAt(60, 32).blue() > 240 && surface.pixelAt(60, 32).red() < 15)
    }

    @Test fun `blending takes the colour under the brush and never thins the paint`() {
        // At its first touch Normal takes 1 - (1 - Blending)^2.1 of the colour under it, as the reference strokes do.
        listOf(.1f to .20f, .3f to .53f, .6f to .85f, .9f to .99f).forEach { (blending, share) ->
            assertEquals("share at $blending", share, PaintBlending.normalShare(blending), .015f)
        }
        val half = PaintBlending.paint(blueColor, redColor, .5f, 0f)
        assertEquals(PaintBlending.normalShare(.5f), half.r, .01f); assertEquals(1f, half.a, 1e-4f)
        val overEmpty = PaintBlending.paint(blueColor, MixColor.CLEAR, .6f, 0f)
        assertEquals("the empty canvas gives no colour of its own", 1f, overEmpty.b, .01f)
        assertEquals("and does not thin the paint", 1f, overEmpty.a, 1e-4f)
        val surface = blended(WetMixSettings(blending = .6f))
        assertTrue("on the band red mixes in: ${Integer.toHexString(surface.pixelAt(60, 32))}",
            surface.pixelAt(60, 32).red() > 80 && surface.pixelAt(60, 32).blue() > 60)
    }

    @Test fun `the brush samples its own fresh paint as well as the layer`() {
        val sampled = PaintBlending.pickup(redColor, blueColor)
        assertEquals(.5f, sampled.r, 1e-4f); assertEquals(.5f, sampled.b, 1e-4f); assertEquals(1f, sampled.a, 1e-4f)
        assertEquals("over nothing it samples only its own paint", 1f, PaintBlending.pickup(MixColor.CLEAR, blueColor).b, 1e-4f)
        assertEquals(.5f, PaintBlending.pickup(MixColor.CLEAR, blueColor).a, 1e-4f)
    }

    @Test fun `water thins the paint to nothing over an empty canvas, and not at all over opaque paint`() {
        assertEquals(0f, PaintBlending.paint(blueColor, MixColor.CLEAR, 0f, 1f, cover = 0f).a, 1e-4f)
        assertEquals(1f, PaintBlending.paint(blueColor, redColor, .3f, .7f, cover = 1f).a, 1e-4f)
        assertEquals("half opaque paint under it", .5f + .5f * PaintBlending.waterOpacity(.7f),
            PaintBlending.paint(blueColor, redColor, .3f, .7f, cover = .5f).a, 1e-4f)
        val wet = blended(WetMixSettings(water = .7f))
        val dry = blended(WetMixSettings())
        assertTrue("past the band the watered stroke is fainter: ${wet.pixelAt(150, 32).alpha()} vs ${dry.pixelAt(150, 32).alpha()}",
            wet.pixelAt(150, 32).alpha() < dry.pixelAt(150, 32).alpha() - 60)
        assertTrue("over the band it stays opaque: ${wet.pixelAt(60, 32).alpha()}", wet.pixelAt(60, 32).alpha() > 250)
    }

    @Test fun `persistence carries the red further past the band`() {
        assertTrue("even none keeps most per dab", PaintBlending.keptPerDab(0f, .1f) > .8f)
        assertTrue("full keeps more", PaintBlending.keptPerDab(1f, .1f) > PaintBlending.keptPerDab(0f, .1f))
        assertTrue("a wider gap keeps less per dab", PaintBlending.keptPerDab(.8f, .2f) < PaintBlending.keptPerDab(.8f, .1f))
        val short = blended(WetMixSettings(blending = .8f, persistence = 0f, keepOpacity = true))
        val long = blended(WetMixSettings(blending = .8f, persistence = .9f, keepOpacity = true))
        val past = 200
        assertTrue("long persistence drags red further: ${Integer.toHexString(long.pixelAt(past, 32))} vs ${Integer.toHexString(short.pixelAt(past, 32))}",
            long.pixelAt(past, 32).red() > short.pixelAt(past, 32).red() + 40)
    }

    @Test fun `a blending stroke stays solid where it passes over nothing`() {
        val surface = blended(WetMixSettings(blending = .5f))
        assertTrue("past the band: ${Integer.toHexString(surface.pixelAt(200, 32))}", surface.pixelAt(200, 32).alpha() > 240)
    }

    @Test fun `with pressure driving blending a light touch blends and a full press lays the colour`() {
        assertEquals(.8f, PaintBlending.blendingAt(.8f, true, 0f), 1e-4f)
        assertEquals(0f, PaintBlending.blendingAt(.8f, true, 1f), 1e-4f)
        assertEquals(.8f, PaintBlending.blendingAt(.8f, false, 1f), 1e-4f)
        val light = blended(WetMixSettings(blending = .8f, blendingByPressure = true), pressure = .1f)
        val firm = blended(WetMixSettings(blending = .8f, blendingByPressure = true), pressure = 1f)
        assertTrue("a light touch mixes in more red", light.pixelAt(60, 32).red() > firm.pixelAt(60, 32).red() + 60)
    }

    @Test fun `with pressure driving water a lighter touch holds more water, and dry paint stays dry`() {
        assertEquals(.3f, PaintBlending.waterAt(.3f, true, 1f), 1e-4f)
        assertEquals(1f, PaintBlending.waterAt(.3f, true, 0f), 1e-4f)
        assertEquals(.65f, PaintBlending.waterAt(.3f, true, .5f), 1e-4f)
        assertEquals(0f, PaintBlending.waterAt(0f, true, .1f), 1e-4f)
        assertEquals(.3f, PaintBlending.waterAt(.3f, false, .1f), 1e-4f)
        val light = blended(WetMixSettings(water = .3f, waterByPressure = true), pressure = .2f)
        val firm = blended(WetMixSettings(water = .3f, waterByPressure = true), pressure = 1f)
        assertTrue("a light touch lays thinner paint over the empty side",
            light.pixelAt(180, 32).alpha() + 40 < firm.pixelAt(180, 32).alpha())
    }

    @Test fun `below the blur pressure the brush spreads what it carries and lays none of its own colour`() {
        assertTrue(PaintBlending.blursOnly(.5f, .3f))
        assertTrue(!PaintBlending.blursOnly(.5f, .5f))
        assertTrue(!PaintBlending.blursOnly(0f, 0f))
        val blur = blended(WetMixSettings(blurPressure = .5f), pressure = .3f)
        assertTrue("over the band it drags red, no blue", blur.pixelAt(60, 32).red() > 200 && blur.pixelAt(60, 32).blue() < 30)
        assertTrue("past the carried colour it lays nothing", blur.pixelAt(215, 32).alpha() < 20)
        val paint = blended(WetMixSettings(blurPressure = .5f), pressure = .8f)
        assertTrue("above it the brush paints blue", paint.pixelAt(180, 32).blue() > 200 && paint.pixelAt(180, 32).alpha() > 200)
    }

    /**
     * The paint modes against sample strokes: an amber brush (224, 163, 20) at Blending 30%
     * drawn across violet (130, 75, 241) left Vivid (177, 104, 130), Deep (165, 102, 127) and
     * Multiply (152, 87, 88). Normal is checked stroke by stroke in PaintBlendReferenceTableTest.
     */
    @Test fun `the paint modes mix the carried colour as the sample strokes do`() {
        val amber = MixColor(224 / 255f, 163 / 255f, 20 / 255f, 1f)
        val violet = MixColor(130 / 255f, 75 / 255f, 241 / 255f, 1f)
        fun mixed(mode: Int) = PaintBlending.paint(amber, violet, .3f, 0f, 1f, mode).let {
            listOf(it.r * 255f, it.g * 255f, it.b * 255f)
        }
        fun near(name: String, expected: List<Int>, mode: Int, tolerance: Float) = mixed(mode).zip(expected).forEach { (got, want) ->
            assertEquals("$name ${mixed(mode)}", want.toFloat(), got, tolerance)
        }
        near("vivid", listOf(177, 104, 130), app.inkloom.document.PaintMixMode.VIVID, 14f)
        near("deep", listOf(165, 102, 127), app.inkloom.document.PaintMixMode.DEEP, 5f)
        near("multiply", listOf(152, 87, 88), app.inkloom.document.PaintMixMode.MULTIPLY, 6f)
        // Over nothing every mode lays the drawing colour.
        listOf(0, 1, 2, 3).forEach { mode ->
            val alone = PaintBlending.paint(amber, MixColor.CLEAR, .3f, 0f, 0f, mode)
            assertEquals(224 / 255f, alone.r, .01f); assertEquals(20 / 255f, alone.b, .01f)
        }
    }

    @Test fun `older saved mix modes are unchanged and the new one survives normalizing`() {
        assertEquals(ColorMixMode.SMEAR, ColorMixMode.normalize(ColorMixMode.SMEAR))
        assertEquals(ColorMixMode.PAINT_BLEND, ColorMixMode.normalize(ColorMixMode.PAINT_BLEND))
    }

    @Test fun `the fluid brush set runs, and its blending brushes are paint blend`() {
        val fluid = app.inkloom.model.SystemBrushCatalog.brushes.filter { it.groupName == app.inkloom.model.SystemBrushCatalog.PAINT_BLEND_GROUP }
        assertEquals(5, fluid.size)
        fluid.forEach { brush -> assertTrue(brush.name, app.inkloom.importer.BrushLibraryInventory.executable(brush)) }
        val presets = fluid.map { app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(it) }.filter { it.wetMix != null }
        assertEquals(3, presets.size)
        assertTrue(presets.all { it.wetMix?.mixMode == ColorMixMode.PAINT_BLEND })
        // The settings only take effect when the wet engine draws the brush.
        presets.forEach { preset ->
            assertEquals(preset.identity.name, app.inkloom.brushpresetv5.RenderBackend.WET_PAINT,
                app.inkloom.brushpresetv5.CompiledBrushProgramV5.compile(preset).backend)
        }
    }
}
