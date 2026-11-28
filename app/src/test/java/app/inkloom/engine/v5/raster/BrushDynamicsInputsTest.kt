package app.inkloom.engine.v5.raster

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.stroke.StrokeShapingProgram
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's Tilt, Speed and Random inputs and spray pressure, judged by the stroke they leave. */
class BrushDynamicsInputsTest {
    private fun stroke(op: PaintOp, tilt: Float = 0f, pressure: Float = 1f, step: Long = 8_000_000L, width: Int = 200): PixelTileSurface {
        val surface = (op as? Probe)?.surface ?: error("probe")
        val session = op.begin(PaintOpContext(3L, 0L, "dynamics")) as PublishablePaintOpSession
        val samples = (0..40).map { i -> StrokeSample(i.toLong(), DocumentPoint(10f + i * (width - 20) / 40f, 32f), i * step, pressure, tilt, 0f) }
        session.apply(PaintBatch(3L, 0L, samples, null, false))
        session.finish(PaintBatch.empty(3L, 1L, true))
        session.publish().record.close()
        return surface
    }

    /** A paint op on its own surface, shaped by [program]. */
    private class Probe(val surface: PixelTileSurface, inner: PaintOp, program: StrokeShapingProgram) : PaintOp by StrokeShapingPaintOp(inner, program)

    private fun pen(program: StrokeShapingProgram, opacity: Float = 1f): Probe {
        val surface = PixelTileSurface(200, 64)
        return Probe(surface, DryInkPaintOp(surface, DryInkDefinition(20f, 0xff000000.toInt(), opacity = opacity, minimumPressureScale = 1f)), program)
    }

    private fun widths(surface: PixelTileSurface) = (20 until 180).map { x -> (0 until 64).count { y -> surface.pixelAt(x, y) ushr 24 > 128 } }

    @Test fun `random size varies the width along the stroke, the same way every time`() {
        val program = StrokeShapingProgram(randomSizeMinimum = .2f, randomSeed = 9)
        val first = widths(stroke(pen(program)))
        assertTrue("random size changes the width: ${first.min()}..${first.max()}", first.max() - first.min() >= 6)
        assertEquals(first, widths(stroke(pen(program))))
        val plain = widths(stroke(pen(StrokeShapingProgram(speedScale = 1f).copy())))
        assertTrue(plain.max() - plain.min() <= 1)
    }

    @Test fun `tilt drives density from its minimum upright to full laid flat`() {
        val program = StrokeShapingProgram(tiltFlowMinimum = .25f)
        val upright = stroke(pen(program, opacity = .8f), tilt = 0f).pixelAt(100, 32) ushr 24
        val flat = stroke(pen(program, opacity = .8f), tilt = (Math.PI / 2).toFloat()).pixelAt(100, 32) ushr 24
        assertEquals(204f, flat.toFloat(), 3f)
        assertEquals(51f, upright.toFloat(), 3f)
    }

    @Test fun `speed drives density`() {
        val program = StrokeShapingProgram(speedFlow = PressureResponse(true, .2f), fullSpeedPixelsPerMs = 1f)
        val slow = stroke(pen(program, opacity = .8f), step = 80_000_000L).pixelAt(100, 32) ushr 24
        val fast = stroke(pen(program, opacity = .8f), step = 1_000_000L).pixelAt(100, 32) ushr 24
        assertTrue("fast strokes are denser with speed → density: slow $slow, fast $fast", fast > slow + 60)
    }

    @Test fun `spray particle density and size follow pressure`() {
        val tip = BrushTipMask(8, 8, ByteArray(64) { 255.toByte() })
        fun spray(pressure: Float, density: Boolean, size: Boolean): Int {
            val surface = PixelTileSurface(200, 64)
            val definition = StampBrushDefinition(diameterPixels = 6f, colorArgb = 0xff000000.toInt(), tips = listOf(tip), spacingRatio = 1f,
                spacingReferencePixels = 30f, particlesPerPlot = 12, scatterRadiusPixels = 20f, renderSeed = 4,
                particleDensityPressure = if (density) PressureResponse(true, 0f) else PressureResponse.CONSTANT,
                particleSizePressure = if (size) PressureResponse(true, 0f) else PressureResponse.CONSTANT)
            val op = StampPaintOp(surface, definition)
            val session = op.begin(PaintOpContext(5L, 0L, "spray")) as PublishablePaintOpSession
            session.apply(PaintBatch(5L, 0L, (0..10).map { i -> StrokeSample(i.toLong(), DocumentPoint(20f + i * 16f, 32f), i * 8_000_000L, pressure, 0f, 0f) }, null, false))
            session.finish(PaintBatch.empty(5L, 1L, true))
            session.publish().record.close()
            return (0 until 200).sumOf { x -> (0 until 64).count { y -> surface.pixelAt(x, y) ushr 24 > 0 } }
        }
        assertTrue("light pressure lays fewer particles", spray(.2f, density = true, size = false) < spray(1f, density = true, size = false) * .6f)
        assertTrue("light pressure makes particles smaller", spray(.2f, density = false, size = true) < spray(1f, density = false, size = true) * .6f)
        assertEquals("without dynamics pressure changes nothing", spray(.2f, false, false), spray(1f, false, false))
    }
}
