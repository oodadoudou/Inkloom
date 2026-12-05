package app.inkloom.document

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class FrameShapesTest {
    private val w = 1000f
    private val h = 1400f

    private fun bounds(frame: ComicFrame) = floatArrayOf(
        (0 until frame.count).minOf { frame.x(it) } * w, (0 until frame.count).minOf { frame.y(it) } * h,
        (0 until frame.count).maxOf { frame.x(it) } * w, (0 until frame.count).maxOf { frame.y(it) } * h)

    private fun frame(vararg units: Float) = ComicFrame(points = units.toList().chunked(2).flatMap { (x, y) -> listOf(x / w, y / h) })

    /** An L: a 600 × 600 square with its top-right 300 × 300 quarter missing. */
    private val ell = frame(100f, 100f, 400f, 100f, 400f, 400f, 700f, 400f, 700f, 700f, 100f, 700f)

    @Test fun ellipsesAreFortyEightGonsInsideTheBox() {
        val ellipse = requireNotNull(FrameShapes.ellipse(.1f, .1f, .5f, .3f, w, h))
        assertEquals(FrameShapes.ELLIPSE_SIDES, ellipse.count)
        assertArrayEquals(floatArrayOf(100f, 140f, 500f, 420f), bounds(ellipse), 1f)
        assertTrue(FrameShapes.isConvex(ellipse, w, h))
        assertNull("a flat box makes no ellipse", FrameShapes.ellipse(.1f, .1f, .5f, .1f, w, h))
    }

    @Test fun polygonsNeedArea() {
        assertNotNull(FrameShapes.polygon(listOf(.1f to .1f, .5f to .1f, .3f to .4f), w, h))
        assertNull(FrameShapes.polygon(listOf(.1f to .1f, .5f to .1f), w, h))
        assertNull("three points in a line enclose nothing", FrameShapes.polygon(listOf(.1f to .1f, .2f to .1f, .3f to .1f), w, h))
    }

    @Test fun concaveFramesAreRecognised() {
        assertFalse(FrameShapes.isConvex(ell, w, h))
        assertTrue(FrameShapes.isConvex(FrameGeometry.rectangle(.1f, .1f, .5f, .5f), w, h))
    }

    @Test fun concaveFramesGrowOutwardsWithoutSpikes() {
        val grown = FrameGeometry.grown(ell, 3f, w, h)
        assertEquals(6, grown.size)
        assertEquals(97f, grown.minOf { it.first }, .01f); assertEquals(703f, grown.maxOf { it.first }, .01f)
        // The inner corner moves into the notch.
        assertEquals(403f, grown[2].first, .01f); assertEquals(397f, grown[2].second, .01f)
        // A needle-sharp corner is bevelled instead of reaching far away.
        val needle = frame(100f, 500f, 900f, 495f, 900f, 505f)
        val tip = FrameGeometry.grown(needle, 4f, w, h)[0]
        assertTrue(hypot(tip.first - 100f, tip.second - 500f) <= 16.01f)
    }

    @Test fun combiningFramesInAnLMakesAnL() {
        val grid = FrameGeometry.divideEqually(FrameGeometry.rectangle(.1f, .1f, .9f, .9f), 2, 2, 40f, 40f, w, h)
        val (topLeft, topRight, bottomLeft) = grid
        val combined = FrameShapes.combine(listOf(topLeft, bottomLeft, topRight), w, h, 40f)
        assertEquals(topLeft.id, combined.id)
        assertEquals(6, combined.count)
        assertArrayEquals(floatArrayOf(100f, 140f, 900f, 1260f), bounds(combined), 1f)
        assertFalse(FrameShapes.isConvex(combined, w, h))
        // The missing bottom-right frame stays outside.
        assertNull(FrameGeometry.frameAt(listOf(combined), .75f, .8f))
        assertNotNull("the gutter between joined frames is covered", FrameGeometry.frameAt(listOf(combined), .3f, .5f))
    }

    @Test fun combiningTwoStackedFramesMakesTheirRectangle() {
        val pieces = requireNotNull(FrameGeometry.divide(FrameGeometry.pageFrame(w, h, 100f), 0f, .5f, 1f, .5f, 60f, w, h))
        val combined = FrameShapes.combine(pieces, w, h, 60f)
        assertEquals(4, combined.count)
        assertArrayEquals(floatArrayOf(100f, 100f, 900f, 1300f), bounds(combined), 1f)
    }

    @Test fun farApartFramesFallBackToTheirHull() {
        val a = FrameGeometry.rectangle(.1f, .1f, .2f, .2f); val b = FrameGeometry.rectangle(.7f, .7f, .8f, .8f)
        val combined = FrameShapes.combine(listOf(a, b), w, h, 10f)
        assertArrayEquals(floatArrayOf(100f, 140f, 800f, 1120f), bounds(combined), .5f)
    }

    @Test fun combiningRoughFramesKeepsTheRoughLine() {
        val pieces = requireNotNull(FrameGeometry.divide(FrameGeometry.pageFrame(w, h, 100f), 0f, .5f, 1f, .5f, 60f, w, h)).map { it.copy(rough = true) }
        assertTrue(FrameShapes.combine(pieces, w, h, 60f).rough)
        val far = listOf(FrameGeometry.rectangle(.1f, .1f, .2f, .2f), FrameGeometry.rectangle(.7f, .7f, .8f, .8f)).map { it.copy(rough = true) }
        assertTrue(FrameShapes.combine(far, w, h, 10f).rough)
    }

    @Test fun simplifyingDropsCornersOnStraightEdges() {
        val square = listOf(0f to 0f, 50f to .2f, 100f to 0f, 100f to 100f, 0f to 100f)
        assertEquals(4, FrameShapes.simplifyClosed(square, 1f).size)
        assertEquals(5, FrameShapes.simplifyClosed(square, .1f).size)
    }
}
