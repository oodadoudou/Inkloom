package app.inkloom.engine.v5.raster

import app.inkloom.document.CspAntiAlias
import app.inkloom.document.CspTextureComposite
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.importer.SutSprayDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Brush settings that drew wrongly in a dual brush, a texture's Outline, a wet round tip or a .sut spray. */
class CspBrushLeftoversTest {
    @Test
    fun dualBrushWithDarkenDoesNotBuildUpOverlappingTips() {
        val primary = stamp().copy(flow = .4f, spacingRatio = .08f)
        val built = alphaAlongStroke(primary)
        val darkened = alphaAlongStroke(primary.copy(darkenTips = true))
        assertTrue("overlapping tips build up without Darken: $built", built > 200)
        assertTrue("Darken keeps one tip's density: $darkened", darkened in 90..115)
    }

    @Test
    fun dualBrushAppliesAPerStrokeTextureToItsCoverage() {
        val textured = stamp().copy(grain = checkerGrain(), grainDensity = 1f, grainPerPlot = false, grainScalePercent = 100f)
        val pixels = dualStroke(textured)
        val inked = (20 until 108).map { x -> pixels[32 * 128 + x] ushr 24 and 0xff }
        assertTrue("the texture's light cells stay light: ${inked.min()}", inked.min() < 60)
        assertTrue("the texture's dark cells are inked: ${inked.max()}", inked.max() > 200)
    }

    @Test
    fun outlineTextureFollowsTheTexturesOwnEdges() {
        val soft = stamp().copy(tips = listOf(BrushTipMask.solidCircle(32, .1f)), diameterPixels = 24f,
            grainDensity = 1f, grainMode = CspTextureComposite.OUTLINE)
        val flat = BrushTipMask(8, 8, ByteArray(64) { 255.toByte() })
        assertFalse("Outline must see the texture, not only the stroke's edge",
            tap(soft.copy(grain = checkerGrain())).contentEquals(tap(soft.copy(grain = flat))))
    }

    @Test
    fun hardWetRoundTipHasCspsMiddleEdgeRamp() {
        val wet = WetPaintDefinition(20f, 0xff000000.toInt(), opacity = 1f, flow = 1f, hardness = 1f,
            charge = 1f, dilution = 0f, attack = 1f, pull = 0f, antiAlias = CspAntiAlias.MEDIUM, renderSeed = 5)
        val surface = PixelTileSurface(64, 64)
        val session = WetPaintOp(surface, wet).begin(PaintOpContext(9, 0, "wet-edge")) as WetPaintOp.Session
        session.apply(PaintBatch(9, 0, listOf(StrokeSample(1, DocumentPoint(32f, 32f), 1, 1f, 0f, 0f)), null, false))
        session.finish(PaintBatch.empty(9, 1, true))
        session.publish().record.close()
        val snapshot = surface.snapshot()
        val centre = snapshot.pixelAt(32, 32) ushr 24 and 0xff
        // Pixel 41's centre lies half a pixel inside the edge: CSP's Middle puts it at a third.
        val edge = snapshot.pixelAt(41, 32) ushr 24 and 0xff
        assertEquals(.33f, edge / centre.toFloat(), .08f)
    }

    @Test
    fun sutSprayDirectionReadsCspsOwnSprayTools() {
        assertEquals(SutSprayDirection.WHOLE_SPRAY, SutSprayDirection.decode(257)) // Sparkle
        assertEquals(SutSprayDirection.TOWARD_CENTER, SutSprayDirection.decode(513)) // Splash
        assertEquals(SutSprayDirection.NONE, SutSprayDirection.decode(129)) // Leaves: None with Random
        assertEquals(SutSprayDirection.LINE, SutSprayDirection.decode(131))
    }

    private fun alphaAlongStroke(primary: StampBrushDefinition): Int = dualStroke(primary)[32 * 128 + 64] ushr 24 and 0xff

    /** A stroke whose dual tip is solid, so Multiply shows the main tip's own coverage. */
    private fun dualStroke(primary: StampBrushDefinition): IntArray {
        val surface = PixelTileSurface(128, 64)
        val secondary = stamp().copy(renderSeed = 91, spacingRatio = .08f)
        val session = StampPaintOp(surface, primary, secondaryDefinitions = listOf(secondary),
            dualComposite = DualBrushCompositeDefinition(DualBrushCompositeMode.MULTIPLY))
            .begin(PaintOpContext(4, 0, "dual")) as StampPaintOp.Session
        session.apply(PaintBatch(4, 0, listOf(sample(1, 16f, 32f), sample(2, 112f, 32f)), null, false))
        session.finish(PaintBatch.empty(4, 1, terminal = true))
        val published = session.publish()
        return published.snapshot.copyPremultipliedPixels(PixelRect(0, 0, 128, 64)).also { published.record.close() }
    }

    private fun tap(brush: StampBrushDefinition): IntArray {
        val surface = PixelTileSurface(64, 64)
        val session = StampPaintOp(surface, brush).begin(PaintOpContext(6, 0, "outline")) as StampPaintOp.Session
        session.apply(PaintBatch(6, 0, listOf(sample(0, 32f, 32f)), null, false))
        session.finish(PaintBatch.empty(6, 1, terminal = true))
        val published = session.publish()
        return published.snapshot.copyPremultipliedPixels(PixelRect(16, 16, 48, 48)).also { published.record.close() }
    }

    private fun stamp() = StampBrushDefinition(
        diameterPixels = 20f,
        colorArgb = 0xff000000.toInt(),
        spacingRatio = .2f,
        tips = listOf(BrushTipMask.solidCircle(32, 1f)),
        renderSeed = 43,
    )

    private fun checkerGrain(): BrushTipMask = BrushTipMask(8, 8, ByteArray(64) { index ->
        if ((index % 8 / 2 + index / 8 / 2) % 2 == 0) 255.toByte() else 20.toByte()
    })

    private fun sample(sequence: Long, x: Float, y: Float) = StrokeSample(sequence, DocumentPoint(x, y), sequence * 1_000_000L, 1f, 0f, 0f)
}
