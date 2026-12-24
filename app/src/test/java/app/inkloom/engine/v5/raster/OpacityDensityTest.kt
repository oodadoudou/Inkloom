package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Opacity caps a whole stroke and its Brush density is each tip's own alpha, building up
 * within the stroke; pressure graphs are smooth curves through their points.
 */
class OpacityDensityTest {
    private val solid = BrushTipMask(16, 16, ByteArray(256) { i ->
        val x = i % 16 - 7.5f; val y = i / 16 - 7.5f
        if (x * x + y * y <= 64f) 255.toByte() else 0
    })

    private fun strokeMiddle(opacity: Float, flow: Float): Int {
        val surface = PixelTileSurface(64, 32)
        val op = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 16f, colorArgb = 0xff000000.toInt(), spacingRatio = .05f,
            tips = listOf(solid), opacity = opacity, flow = flow))
        val session = op.begin(PaintOpContext(3L, 0L, "test")) as PublishablePaintOpSession
        session.apply(PaintBatch(3L, 0L, listOf(8f, 56f).mapIndexed { i, x -> StrokeSample(i.toLong(), DocumentPoint(x, 16f), i * 4_000_000L, 1f, 0f, 0f) }, null, false))
        session.finish(PaintBatch.empty(3L, 1L, true))
        session.publish().record.close()
        return surface.pixelAt(32, 16) ushr 24
    }

    @Test fun opacityCapsTheStrokeHoweverManyTipsOverlap() {
        val alpha = strokeMiddle(opacity = .5f, flow = 1f)
        assertTrue("opacity 50 % stays at about half: $alpha", alpha in 120..130)
    }

    @Test fun lowDensityBuildsUpWithinOneStroke() {
        val alpha = strokeMiddle(opacity = 1f, flow = .3f)
        assertTrue("overlapping tips at 30 % density build well past 30 %: $alpha", alpha > 200)
        val capped = strokeMiddle(opacity = .6f, flow = .3f)
        assertTrue("and stop at the opacity: $capped", capped in 140..155)
    }

    /** The alpha a still stroke of [dabs] equal dabs leaves in the middle of its tip, over [under]. */
    private fun dabbed(dabs: Int, flow: Float, opacity: Float = 1f, blend: DryBlend = DryBlend.SOURCE_OVER, under: Int = 0,
                       hueJitter: Float = 0f): Int {
        val surface = PixelTileSurface(32, 32)
        if (under != 0) surface.beginWrite("layer").use { fill ->
            fill.replacePremultipliedPixels(PixelRect(0, 0, 32, 32), IntArray(32 * 32) { under })
            surface.commit(fill).close()
        }
        val op = StampPaintOp(surface, StampBrushDefinition(diameterPixels = 16f, colorArgb = 0xff000000.toInt(), spacingRatio = .05f,
            tips = listOf(solid), opacity = opacity, flow = flow, repeatStationarySamples = true, blend = blend, hueJitterDegrees = hueJitter))
        val session = op.begin(PaintOpContext(3L, surface.revision, "test")) as PublishablePaintOpSession
        session.apply(PaintBatch(3L, 0L, List(dabs) { StrokeSample(it.toLong(), DocumentPoint(16f, 16f), it * 4_000_000L, 1f, 0f, 0f) }, null, false))
        session.finish(PaintBatch.empty(3L, 1L, true))
        session.publish().record.close()
        return surface.pixelAt(16, 16) ushr 24
    }

    private fun exact(dabs: Int, flow: Float, opacity: Float = 1f): Float =
        255f * opacity * (1f - Math.pow(1.0 - flow, dabs.toDouble()).toFloat())

    @Test fun manyFaintDabsAddUpToWhatTheyShould() {
        for (hueJitter in listOf(0f, 20f))
            for (flow in listOf(.001f, .003f, .01f, .03f, .09f)) for (dabs in listOf(5, 20, 80, 400)) for (opacity in listOf(1f, .5f))
                assertEquals("$dabs dabs at $flow under $opacity", exact(dabs, flow, opacity), dabbed(dabs, flow, opacity, hueJitter = hueJitter).toFloat(), 1f)
    }

    @Test fun anEraserAndLockedOpacityStopAtTheOpacityToo() {
        val black = 0xff000000.toInt()
        assertEquals("half erased", 127.5f, dabbed(200, .3f, .5f, DryBlend.DESTINATION_OUT, under = black).toFloat(), 1f)
        assertEquals("a faint eraser", 255f - exact(40, .01f), dabbed(40, .01f, 1f, DryBlend.DESTINATION_OUT, under = black).toFloat(), 1f)
        assertEquals("the layer's own opacity stays", 255, dabbed(200, .3f, .5f, DryBlend.SOURCE_ATOP, under = black))
    }

    @Test fun aPressureGraphIsASmoothCurveThroughItsPoints() {
        val response = PressureResponse(true, 0f, listOf(0f to 0f, .5f to .2f, 1f to 1f))
        assertEquals(.2f, response.evaluate(.5f), .001f)
        val samples = (0..100).map { response.evaluate(it / 100f) }
        assertTrue("never goes down", samples.zipWithNext().all { (a, b) -> b >= a - 1e-5f })
        // A straight join would give exactly .1 at a quarter; the curve bends below it toward the flat start.
        assertTrue("curved, not a straight join: ${response.evaluate(.25f)}", kotlin.math.abs(response.evaluate(.25f) - .1f) > .005f)
        // Slopes match across the middle point: no corner.
        val before = (response.evaluate(.5f) - response.evaluate(.49f)) / .01f
        val after = (response.evaluate(.51f) - response.evaluate(.5f)) / .01f
        assertEquals(before, after, .15f)
    }

    @Test fun aRoundPenAtLowDensityBuildsUpLikeItsTips() {
        val factory = app.inkloom.model.SystemBrushCatalog.brushes.first { it.id == "system-g-pen" }
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(factory)
        fun program(flow: Float, gap: Float?) = app.inkloom.brushpresetv5.CompiledBrushProgramV5.compile(preset.copy(
            deposition = preset.deposition.copy(flow = flow),
            spacing = gap?.let { app.inkloom.brushpresetv5.SpacingSettings(app.inkloom.brushpresetv5.SpacingMode.RELATIVE, it) }))
        val dense = app.inkloom.engine.v5.tools.BrushProgramPaintOps.ribbonDensity(program(.3f, .1f))
        assertTrue("30 % tips every 10 % of the size build to nearly full: $dense", dense > .95f)
        val wide = app.inkloom.engine.v5.tools.BrushProgramPaintOps.ribbonDensity(program(.3f, .5f))
        assertTrue("a wide gap builds less: $wide", wide in .4f..dense)
        assertEquals(1f, app.inkloom.engine.v5.tools.BrushProgramPaintOps.ribbonDensity(program(1f, null)), 0f)
    }
}
