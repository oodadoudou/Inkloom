package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.TipFlip
import app.inkloom.document.CspAntiAlias
import app.inkloom.document.CspTextureComposite
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's Anti-aliasing, Texture mode, Apply by each plot, tip flips and Darken, judged by the pixels they leave. */
class BrushEdgeAndTextureTest {
    private val solid = BrushTipMask(16, 16, ByteArray(256) { i ->
        val x = i % 16 - 7.5f; val y = i / 16 - 7.5f
        if (x * x + y * y <= 64f) 255.toByte() else 0
    })
    /** Texture: holes (0) on every third column, solid elsewhere. */
    private val stripes = BrushTipMask(6, 6, ByteArray(36) { i -> if (i % 6 < 2) 0 else 255.toByte() })

    private fun alphas(surface: PixelTileSurface) = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight))
        .map { it ushr 24 }

    private fun stroke(op: PaintOp, points: List<Pair<Float, Float>>) {
        val session = op.begin(PaintOpContext(7L, 0L, "test")) as PublishablePaintOpSession
        session.apply(PaintBatch(7L, 0L, points.mapIndexed { i, (x, y) -> StrokeSample(i.toLong(), DocumentPoint(x, y), i * 4_000_000L, 1f, 0f, 0f) }, null, false))
        session.finish(PaintBatch.empty(7L, 1L, true))
        session.publish().record.close()
    }

    private fun pen(antiAlias: Int): List<Int> {
        val surface = PixelTileSurface(64, 32)
        stroke(DryInkPaintOp(surface, DryInkDefinition(9.3f, 0xff000000.toInt(), minimumPressureScale = 1f, antiAlias = antiAlias)),
            listOf(4f to 7f, 60f to 25f))
        return alphas(surface)
    }

    @Test fun `anti-aliasing none leaves only full or empty pixels on a pen, and strong softens the edge most`() {
        val none = pen(CspAntiAlias.NONE)
        assertTrue(none.any { it == 255 })
        assertTrue("a None edge has no half pixels", none.all { it == 0 || it == 255 })
        val partial = listOf(CspAntiAlias.WEAK, CspAntiAlias.MEDIUM, CspAntiAlias.STRONG).map { mode -> pen(mode).count { it in 1..254 } }
        assertTrue("weaker anti-aliasing keeps fewer soft pixels: $partial", partial[0] < partial[1] && partial[1] < partial[2])
    }

    private fun stamp(definition: StampBrushDefinition, points: List<Pair<Float, Float>>, size: Int = 48): PixelTileSurface =
        PixelTileSurface(size, size).also { stroke(StampPaintOp(it, definition), points) }

    private fun tipStamp(antiAlias: Int = CspAntiAlias.MEDIUM, mode: Int = CspTextureComposite.MULTIPLY, perPlot: Boolean = true,
                         grainDensity: Float = 0f) = StampBrushDefinition(diameterPixels = 15f, colorArgb = 0xff000000.toInt(), spacingRatio = .1f,
        tips = listOf(solid), grain = stripes.takeIf { grainDensity > 0f }, grainDensity = grainDensity, grainMovement = 1f,
        antiAlias = antiAlias, grainMode = mode, grainPerPlot = perPlot)

    @Test fun `anti-aliasing none leaves only full or empty pixels on a stamped tip too`() {
        val none = alphas(stamp(tipStamp(CspAntiAlias.NONE), listOf(24.3f to 24.6f)))
        assertTrue(none.any { it == 255 } && none.all { it == 0 || it == 255 })
        assertTrue(alphas(stamp(tipStamp(), listOf(24.3f to 24.6f))).any { it in 1..254 })
    }

    @Test fun `each texture mode paints its own stroke`() {
        val line = listOf(6f to 24f, 42f to 24f)
        val strokes = CspTextureComposite.documentedModes.associateWith { mode -> alphas(stamp(tipStamp(mode = mode, grainDensity = .7f), line)) }
        val multiply = strokes.getValue(CspTextureComposite.MULTIPLY)
        CspTextureComposite.documentedModes.filter { it != CspTextureComposite.MULTIPLY && it != CspTextureComposite.HEIGHT && it != CspTextureComposite.OUTLINE }
            .forEach { mode -> assertFalse("${CspTextureComposite.displayName(mode)} paints as Multiply", strokes.getValue(mode) == multiply) }
    }

    @Test fun `with apply by each plot off the texture holes stay open however many dabs overlap`() {
        val line = listOf(6f to 24f, 42f to 24f)
        val perStroke = stamp(tipStamp(perPlot = false, grainDensity = .8f), line)
        val perPlot = stamp(tipStamp(perPlot = true, grainDensity = .8f), line)
        // Along the middle of the stroke: the texture's holes are the faintest pixels, its solid parts the strongest.
        fun row(surface: PixelTileSurface) = (14..34).map { surface.pixelAt(it, 24) ushr 24 }
        val hole = row(perStroke).min()
        assertTrue("the texture's solid parts are painted: ${row(perStroke).max()}", row(perStroke).max() > 200)
        assertTrue("a hole keeps at most 1 − density of the paint: $hole", hole <= (255 * .2f).toInt() + 2)
        assertTrue("each-plot texture fills the holes as dabs overlap: ${row(perPlot).min()}", row(perPlot).min() > hole + 60)
    }

    @Test fun `a flipped tip mirrors and darken stops overlapping dabs from building up`() {
        val half = BrushTipMask(16, 16, ByteArray(256) { i -> if (i % 16 < 8) 255.toByte() else 0 })
        val base = StampBrushDefinition(diameterPixels = 16f, colorArgb = 0xff000000.toInt(), tips = listOf(half))
        val plain = stamp(base, listOf(24f to 24f))
        val flipped = stamp(base.copy(flipHorizontal = TipFlip.ON), listOf(24f to 24f))
        assertTrue(plain.pixelAt(19, 24) ushr 24 > 200 && plain.pixelAt(29, 24) ushr 24 < 30)
        assertTrue(flipped.pixelAt(29, 24) ushr 24 > 200 && flipped.pixelAt(19, 24) ushr 24 < 30)

        val light = StampBrushDefinition(diameterPixels = 16f, colorArgb = 0xff000000.toInt(), opacity = .4f, spacingRatio = .1f, tips = listOf(solid))
        val built = stamp(light, listOf(10f to 24f, 38f to 24f)).pixelAt(24, 24) ushr 24
        val darkened = stamp(light.copy(darkenTips = true), listOf(10f to 24f, 38f to 24f)).pixelAt(24, 24) ushr 24
        assertTrue("overlapping light dabs build up: $built", built > 200)
        assertEquals("with Darken they stay at one dab's opacity", (255 * .4f).toInt().toFloat(), darkened.toFloat(), 2f)
    }
}
