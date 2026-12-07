package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.EdgeSoftness
import app.inkloom.brushpresetv5.WetMixSettings
import app.inkloom.document.ColorMixMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The five edge steps against sample strokes 50 px wide: the edge (the width over which the
 * cross-section rises from 10% to 90% of its peak, over its width at half the peak) and the peak,
 * relative to the hardest step's.
 */
class EdgeSoftnessTest {
    private val sampleEdges = listOf(.36f, .17f, .10f, .06f, .03f)
    private val samplePeaks = listOf(158 / 185f, 171 / 185f, 177 / 185f, 184 / 185f, 1f)

    @Test fun `each edge step strokes like its sample`() {
        EdgeSoftness.steps.forEachIndexed { index, step ->
            val (edge, peak) = profile(step.hardness, step.flow)
            assertEquals("step ${index + 1} edge", sampleEdges[index], edge, sampleEdges[index] * .12f)
            assertEquals("step ${index + 1} peak", samplePeaks[index], peak, .04f)
        }
    }

    @Test fun `a brush is on a step only at that step's hardness and flow, and applying one changes nothing else`() {
        val preset = app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(
            app.inkloom.model.SystemBrushCatalog.brushes.first { it.id == "system-fluid-watercolor" })
        assertEquals(4, EdgeSoftness.stepOf(preset))
        val soft = EdgeSoftness.apply(preset, 0)
        assertEquals(0, EdgeSoftness.stepOf(soft))
        assertEquals(.25f, soft.tip.hardness, 1e-6f)
        assertEquals(.25f, soft.deposition.flow, 1e-6f)
        assertEquals(preset.copy(tip = soft.tip, deposition = soft.deposition), soft)
        assertEquals(null, EdgeSoftness.stepOf(soft.copy(deposition = soft.deposition.copy(flow = .5f))))
    }

    /** The edge ratio and peak alpha of a black 50 px paint-blend stroke. */
    private fun profile(hardness: Float, flow: Float, diameter: Float = 50f): Pair<Float, Float> {
        val surface = PixelTileSurface(400, 120)
        val op = WetPaintOp(surface, WetPaintDefinition(diameterPixels = diameter, colorArgb = 0xff000000.toInt(), hardness = hardness,
            charge = 1f, attack = 1f, spacingRatio = .1f, flow = flow, mixSettings = WetMixSettings(mixMode = ColorMixMode.PAINT_BLEND)))
        val session = op.begin(PaintOpContext(1L, surface.revision, "edge")) as PublishablePaintOpSession
        val samples = (0..100).map { i -> StrokeSample(i.toLong(), DocumentPoint(60f + i * 2.8f, 60f), i * 4_000_000L, 1f, 0f, 0f) }
        session.apply(PaintBatch(1L, 0L, samples, null, false))
        session.finish(PaintBatch.empty(1L, 1L, true))
        session.publish().record.close()
        val alpha = (0 until 120).map { y -> (surface.pixelAt(200, y) ushr 24) / 255f }
        val peak = alpha.max()
        // Sub-pixel crossings on the upper half of the cross-section.
        fun crossing(level: Float): Float {
            val target = peak * level
            for (y in 1..60) if (alpha[y] >= target) {
                val below = alpha[y - 1]
                return y - 1 + (target - below) / (alpha[y] - below).coerceAtLeast(1e-6f)
            }
            return 60f
        }
        return (crossing(.9f) - crossing(.1f)) / (2f * (60f - crossing(.5f))) to peak
    }
}
