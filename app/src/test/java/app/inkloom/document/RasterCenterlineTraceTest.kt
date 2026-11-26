package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class RasterCenterlineTraceTest {
    private val frame = VectorFrame(120, 80, pixelsPerUnit = 1f)
    private val ink = 0xFF202020.toInt()

    private fun canvas(background: Int = 0, draw: (set: (Int, Int) -> Unit) -> Unit): IntArray {
        val pixels = IntArray(frame.width * frame.height) { background }
        draw { x, y -> if (x in 0 until frame.width && y in 0 until frame.height) pixels[y * frame.width + x] = ink }
        return pixels
    }

    private fun bar(set: (Int, Int) -> Unit, x0: Int, x1: Int, y0: Int, y1: Int) { for (y in y0..y1) for (x in x0..x1) set(x, y) }

    private fun xs(stroke: VectorStroke) = (0 until stroke.pointCount).map { frame.pixelX(stroke.x(it)) }
    private fun ys(stroke: VectorStroke) = (0 until stroke.pointCount).map { frame.pixelY(stroke.y(it)) }

    @Test fun aThickBarBecomesOneLineAlongItsCentre() {
        val traced = RasterCenterlineTrace.trace(canvas { bar(it, 10, 100, 38, 42) }, frame)
        assertEquals(1, traced.strokes.size)
        val line = traced.strokes.single()
        assertTrue("runs along the bar", xs(line).min() < 16f && xs(line).max() > 94f)
        ys(line).forEach { assertEquals("on the centre row", 40.5f, it, .75f) }
        assertEquals("as wide as the ink", 5f, line.diameter * frame.pixelsPerUnit, 1.01f)
        assertTrue("simplified to a few points", line.pointCount <= 6)
        assertEquals(ink or 0xFF000000.toInt(), line.colorArgb)
    }

    @Test fun aCrossSplitsAtItsJunction() {
        val traced = RasterCenterlineTrace.trace(canvas { bar(it, 10, 100, 39, 41); bar(it, 54, 56, 5, 75) }, frame)
        assertTrue("arms meet at the junction (${traced.strokes.size} lines)", traced.strokes.size in 2..4)
        val ends = traced.strokes.flatMap { listOf(xs(it).first() to ys(it).first(), xs(it).last() to ys(it).last()) }
        assertTrue("every arm reaches its tip", listOf(10f to 40f, 100f to 40f, 55f to 5f, 55f to 75f).all { (x, y) ->
            ends.any { (ex, ey) -> abs(ex - x) < 4f && abs(ey - y) < 4f }
        })
    }

    @Test fun aRingBecomesAClosedLine() {
        val traced = RasterCenterlineTrace.trace(canvas { set ->
            for (y in 0 until frame.height) for (x in 0 until frame.width) {
                val d = kotlin.math.hypot(x + .5f - 60f, y + .5f - 40f)
                if (d in 24f..27f) set(x, y)
            }
        }, frame)
        assertEquals(1, traced.strokes.size)
        val line = traced.strokes.single()
        assertEquals(xs(line).first(), xs(line).last(), 1.5f)
        assertEquals(ys(line).first(), ys(line).last(), 1.5f)
        (0 until line.pointCount).forEach { i ->
            assertEquals(25.5f, kotlin.math.hypot(xs(line)[i] - 60f, ys(line)[i] - 40f), 1.2f)
        }
    }

    @Test fun darkLinesOnAnOpaqueScanAreTheInk() {
        val traced = RasterCenterlineTrace.trace(canvas(background = 0xFFFFFFFF.toInt()) { bar(it, 20, 90, 20, 22) }, frame)
        assertEquals(1, traced.strokes.size)
        assertEquals(21.5f, ys(traced.strokes.single()).average().toFloat(), .75f)
    }

    @Test fun emptyLayersAndSpecksGiveNoLines() {
        assertTrue(RasterCenterlineTrace.trace(IntArray(frame.width * frame.height), frame).strokes.isEmpty())
        assertTrue(RasterCenterlineTrace.trace(canvas { it(30, 30) }, frame).strokes.isEmpty())
    }

    @Test fun cancellingStopsTheTrace() {
        assertTrue(RasterCenterlineTrace.trace(canvas { bar(it, 10, 100, 38, 42) }, frame) { true }.strokes.isEmpty())
    }

    @Test fun theDistanceTransformMeasuresHalfWidths() {
        val mask = BooleanArray(frame.width * frame.height) { i -> i / frame.width in 30..36 }
        val d = RasterCenterlineTrace.distances(mask, frame.width, frame.height)
        assertEquals(4f, d[33 * frame.width + 60], .01f)
        assertEquals(1f, d[30 * frame.width + 60], .01f)
        assertEquals(0f, d[29 * frame.width + 60], .01f)
    }
}
