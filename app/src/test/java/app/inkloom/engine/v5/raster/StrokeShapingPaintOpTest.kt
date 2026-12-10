package app.inkloom.engine.v5.raster

import app.inkloom.brushpresetv5.TaperLengthMode
import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.material.BrushTipMask
import app.inkloom.engine.v5.material.PressureResponse
import app.inkloom.engine.v5.stroke.PaintBatch
import app.inkloom.engine.v5.stroke.StrokeSample
import app.inkloom.engine.v5.stroke.StrokeShapingProgram
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrokeShapingPaintOpTest {
    private val taper = StrokeShapingProgram(taperStartLength = 60f, taperEndLength = 60f)

    @Test fun inkStrokeTapersAtBothEndsAndStaysOneTransaction() {
        val stroke = drawInk(taper)
        val start = thickness(stroke.pixels, 26)
        val middle = thickness(stroke.pixels, 160)
        val end = thickness(stroke.pixels, 294)
        assertTrue("start $start middle $middle", start < middle / 2)
        assertTrue("end $end middle $middle", end < middle / 2)
        assertNear(17, middle, 2)
        assertEquals("one publication, one undo step", 1, stroke.publications)
    }

    @Test fun startTaperDrawsLiveWhileTheEndIsRepaintedAtPenUp() {
        val stroke = drawInk(taper)
        assertTrue(thickness(stroke.livePreview, 26) < thickness(stroke.livePreview, 160) / 2)
        assertNear(thickness(stroke.livePreview, 160), thickness(stroke.livePreview, 294), 1)
        assertTrue(thickness(stroke.pixels, 294) < thickness(stroke.livePreview, 294) / 2)
    }

    @Test fun tailRepaintMatchesAWholeStrokeRepaint() {
        val tail = drawInk(taper)
        val whole = drawInk(taper, checkpoints = false)
        assertTrue(tail.usedCheckpoints)
        assertArrayEquals(whole.pixels, tail.pixels)
    }

    @Test fun aStrokeTooLargeToCheckpointRepaintsWholeAtPenUp() {
        val dropped = drawInk(taper, maxCheckpointedBytes = 1L)
        val whole = drawInk(taper, checkpoints = false)
        assertTrue("no tail checkpoint stays open", !dropped.usedCheckpoints)
        assertArrayEquals(whole.pixels, dropped.pixels)
        assertEquals(1, dropped.publications)
    }

    @Test fun tailCheckpointsStayBoundedOnLongStrokes() {
        val surface = PixelTileSurface(2048, 128, 64)
        val op = StrokeShapingPaintOp(DryInkPaintOp(surface, DryInkDefinition(16f, INK, minimumPressureScale = 1f)), taper)
        val session = op.begin(PaintOpContext(1, surface.revision, "long")) as StrokeShapingPaintOp.Session
        (0 until 1000).chunked(8).forEachIndexed { ordinal, indices ->
            session.apply(PaintBatch(1, ordinal.toLong(), indices.map { sample(it, 20f + it * 2f, 64f) }, null, false))
            assertTrue("open checkpoints ${session.openMarkCount}", session.openMarkCount <= 5)
        }
        session.cancel()
    }

    @Test fun opacityTaperFadesTheTipInsteadOfThinningIt() {
        val fade = drawInk(StrokeShapingProgram(taperEndLength = 80f, taperEndMinimum = 1f, taperOpacity = 1f))
        assertNear(thickness(fade.pixels, 160), thickness(fade.pixels, 250), 1)
        assertTrue(alphaAt(fade.pixels, 296) < alphaAt(fade.pixels, 160) / 3)
    }

    @Test fun aTapWithATaperedBrushStillLeavesAFullDot() {
        val surface = PixelTileSurface(WIDTH, HEIGHT, 64)
        val op = StrokeShapingPaintOp(DryInkPaintOp(surface, DryInkDefinition(16f, INK, minimumPressureScale = 1f)),
            StrokeShapingProgram(taperStartLength = 60f))
        val pixels = draw(surface, op, listOf(sample(0, 100f, 64f))).pixels
        assertNear(17, thickness(pixels, 100), 2)
    }

    @Test fun stampBrushTapersItsDabs() {
        val surface = PixelTileSurface(WIDTH, HEIGHT, 64)
        val stamp = StampBrushDefinition(diameterPixels = 18f, colorArgb = INK, spacingRatio = .1f,
            tips = listOf(BrushTipMask.solidCircle(32, 1f)), renderSeed = 3)
        val pixels = draw(surface, StrokeShapingPaintOp(StampPaintOp(surface, stamp), taper)).pixels
        assertTrue(thickness(pixels, 26) < thickness(pixels, 160) / 2)
        assertTrue(thickness(pixels, 294) < thickness(pixels, 160) / 2)
    }

    @Test fun fastStrokesDrawThinnerWithSpeedDynamics() {
        val program = StrokeShapingProgram(speedSize = PressureResponse(true, .25f, listOf(0f to 1f, 1f to 0f)))
        val slow = drawInk(program, millisecondsPerSample = 40)
        val fast = drawInk(program, millisecondsPerSample = 1)
        assertTrue("slow ${thickness(slow.pixels, 160)} fast ${thickness(fast.pixels, 160)}",
            thickness(fast.pixels, 160) < thickness(slow.pixels, 160) * .5f)
    }

    @Test fun postCorrectionRepaintsTheSmoothedPathOnce() {
        val surface = PixelTileSurface(WIDTH, HEIGHT, 64)
        val op = StrokeShapingPaintOp(DryInkPaintOp(surface, DryInkDefinition(4f, INK, minimumPressureScale = 1f)),
            StrokeShapingProgram(postCorrection = 1f))
        val jitter = (0..90).map { i -> sample(i, 20f + i * 3f, 64f + if (i % 2 == 0) 6f else -6f) }
        val stroke = draw(surface, op, jitter)
        assertTrue("the live preview kept the jitter", inkRows(stroke.livePreview, 160).first < 60)
        val rows = inkRows(stroke.pixels, 160)
        assertTrue("smoothed rows $rows", rows.first >= 60 && rows.last <= 68)
        assertEquals(1, stroke.publications)
    }

    @Test fun sparseInputTapersLikeDenseInput() {
        // Stroke-share tapers that meet mid-stroke, as on a liner: the taper is a curve with a
        // corner where the two ends meet, and 70 px between reports must not cut across it.
        val program = StrokeShapingProgram(taperMode = TaperLengthMode.FRACTION, taperStartLength = .69f,
            taperEndLength = .37f, taperStartMinimum = .4f, taperEndMinimum = .4f)
        fun stroke(step: Int): IntArray {
            val surface = PixelTileSurface(WIDTH, HEIGHT, 64)
            val op = StrokeShapingPaintOp(DryInkPaintOp(surface, DryInkDefinition(16f, INK, minimumPressureScale = 1f)), program)
            return draw(surface, op, (0..280 / step).map { i -> sample(i, 20f + i * step, 64f) }).pixels
        }
        val dense = stroke(2)
        val sparse = stroke(70)
        fun width(pixels: IntArray, x: Int) = (0 until HEIGHT).sumOf { y -> pixels[y * WIDTH + x] ushr 24 } / 255f
        val error = (40 until 280).maxOf { x -> kotlin.math.abs(width(dense, x) - width(sparse, x)) }
        assertTrue("sparse and dense line widths differ by $error px", error <= .05f)
    }

    private class Drawn(val pixels: IntArray, val livePreview: IntArray, val publications: Int, val usedCheckpoints: Boolean)

    private fun drawInk(
        program: StrokeShapingProgram,
        checkpoints: Boolean = true,
        millisecondsPerSample: Long = 8,
        maxCheckpointedBytes: Long = Long.MAX_VALUE,
    ): Drawn {
        val surface = PixelTileSurface(WIDTH, HEIGHT, 64)
        val ink: PaintOp = DryInkPaintOp(surface, DryInkDefinition(16f, INK, minimumPressureScale = 1f))
        val inner = if (checkpoints) ink else WithoutCheckpoints(ink)
        val samples = (0..70).map { i -> sample(i, 20f + i * 4f, 64f, millisecondsPerSample) }
        return draw(surface, StrokeShapingPaintOp(inner, program, maxCheckpointedBytes), samples)
    }

    private fun draw(
        surface: PixelTileSurface,
        op: StrokeShapingPaintOp,
        samples: List<StrokeSample> = (0..70).map { i -> sample(i, 20f + i * 4f, 64f) },
    ): Drawn {
        val session = op.begin(PaintOpContext(1, surface.revision, "shaped")) as StrokeShapingPaintOp.Session
        samples.chunked(5).forEachIndexed { ordinal, chunk ->
            session.apply(PaintBatch(1, ordinal.toLong(), chunk, null, false))
        }
        val usedCheckpoints = session.openMarkCount > 0
        val live = pixels(session.previewSnapshot())
        session.finish(PaintBatch.empty(1, samples.size.toLong(), terminal = true))
        val before = surface.revision
        val published = session.publish()
        val publications = (surface.revision - before).toInt()
        return Drawn(pixels(published.snapshot), live, publications, usedCheckpoints).also { published.record.close() }
    }

    /** Hides the inner session's checkpoints, forcing a whole-stroke repaint. */
    private class WithoutCheckpoints(private val inner: PaintOp) : PaintOp {
        override val capabilities get() = inner.capabilities
        override fun begin(context: PaintOpContext): PaintOpSession {
            val session = inner.begin(context) as PublishablePaintOpSession
            return object : PublishablePaintOpSession by session {}
        }
    }

    private fun assertNear(expected: Int, actual: Int, tolerance: Int) =
        assertTrue("expected $expected ± $tolerance, was $actual", kotlin.math.abs(expected - actual) <= tolerance)

    private fun pixels(snapshot: PixelTileSurfaceSnapshot) = snapshot.copyPremultipliedPixels(PixelRect(0, 0, WIDTH, HEIGHT))

    // Any visible ink: the anti-aliasing ramp lies inside the edge, so the edge pixels are light.
    private fun thickness(pixels: IntArray, x: Int) = (0 until HEIGHT).count { y -> pixels[y * WIDTH + x] ushr 24 > 63 }

    private fun alphaAt(pixels: IntArray, x: Int) = pixels[64 * WIDTH + x] ushr 24

    private fun inkRows(pixels: IntArray, x: Int) = (0 until HEIGHT).filter { y -> pixels[y * WIDTH + x] ushr 24 > 127 }
        .let { rows -> (rows.minOrNull() ?: -1)..(rows.maxOrNull() ?: -1) }

    private fun sample(index: Int, x: Float, y: Float, millisecondsPerSample: Long = 8) =
        StrokeSample(index.toLong(), DocumentPoint(x, y), index * millisecondsPerSample * 1_000_000L, 1f, 0f, 0f)

    private companion object {
        const val WIDTH = 320
        const val HEIGHT = 128
        const val INK = 0xff203040.toInt()
    }
}
