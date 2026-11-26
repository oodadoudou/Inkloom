package app.inkloom.document

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FrameCutTest {
    private val w = 1000f
    private val h = 1000f

    private fun bounds(frame: ComicFrame) = floatArrayOf(
        (0 until frame.count).minOf { frame.x(it) } * w, (0 until frame.count).minOf { frame.y(it) } * h,
        (0 until frame.count).maxOf { frame.x(it) } * w, (0 until frame.count).maxOf { frame.y(it) } * h)

    private fun area(frame: ComicFrame) = abs(FrameShapes.area(FrameShapes.corners(frame, w, h)))

    private fun frame(vararg units: Float) = ComicFrame(points = units.toList().chunked(2).flatMap { (x, y) -> listOf(x / w, y / h) })

    private val square = FrameGeometry.rectangle(.1f, .1f, .9f, .9f)

    @Test fun aStraightCutLeavesTheGutter() {
        val pieces = requireNotNull(FrameCut.split(square, listOf(.5f to .3f, .5f to .6f), 40f, w, h))
        assertEquals(square.id, pieces[0].id)
        val (left, right) = pieces.sortedBy { bounds(it)[0] }
        assertArrayEquals(floatArrayOf(100f, 100f, 480f, 900f), bounds(left), .05f)
        assertArrayEquals(floatArrayOf(520f, 100f, 900f, 900f), bounds(right), .05f)
    }

    @Test fun aFreehandCutFollowsTheLine() {
        // A step: across at y 400 to the middle, down, then across at y 600.
        val line = listOf(0f to .4f, .5f to .4f, .5f to .6f, 1f to .6f)
        val pieces = requireNotNull(FrameCut.split(square, line, 0f, w, h))
        assertEquals(2, pieces.size)
        val total = pieces.sumOf { area(it).toDouble() }.toFloat()
        assertEquals(800f * 800f, total, 1f)
        val upper = pieces.first { FrameGeometry.contains(it, .2f, .2f) }
        assertEquals(6, upper.count)
        assertTrue(FrameGeometry.contains(upper, .7f, .5f))
        assertTrue(!FrameGeometry.contains(upper, .3f, .5f))
    }

    @Test fun concaveFramesAreCutWhereTheLineCrossesThem() {
        // A U: the line across both arms cuts only the stretch nearest the line's start.
        val u = frame(100f, 100f, 300f, 100f, 300f, 700f, 700f, 700f, 700f, 100f, 900f, 100f, 900f, 900f, 100f, 900f)
        val pieces = requireNotNull(FrameCut.split(u, listOf(.15f to .4f, .25f to .4f), 20f, w, h))
        val small = pieces.minBy(::area)
        assertArrayEquals(floatArrayOf(100f, 100f, 300f, 390f), bounds(small), .05f)
        assertEquals(abs(FrameShapes.area(FrameShapes.corners(u, w, h))) - 200f * 20f, pieces.sumOf { area(it).toDouble() }.toFloat(), 1f)
        // Divide uses the same cut for a concave frame.
        assertNotNull(FrameGeometry.divide(u, .15f, .4f, .25f, .4f, 20f, w, h))
    }

    @Test fun aLineMissingTheFrameCutsNothing() {
        assertNull(FrameCut.split(square, listOf(.0f to .02f, .05f to .02f), 10f, w, h))
        assertNull("one point is no line", FrameCut.split(square, listOf(.5f to .5f), 10f, w, h))
        assertNull("a gutter wider than the frame leaves nothing", FrameCut.split(square, listOf(.5f to .3f, .5f to .6f), 2000f, w, h))
    }

    @Test fun cornersAndEdgesAreFoundAndNeighboursFollow() {
        val grid = FrameGeometry.divideEqually(square, 2, 2, 40f, 40f, w, h)
        val (topLeft, topRight, bottomLeft) = grid
        // The top-left frame's bottom-right corner is at (480, 480).
        val corner = requireNotNull(FrameCornerEdit.handleAt(grid, .479f, .481f, 10f, 5f, w, h))
        assertEquals(topLeft.id, corner.frameId); assertTrue(!corner.edge)
        assertEquals(480f, topLeft.x(corner.index) * w, .01f); assertEquals(480f, topLeft.y(corner.index) * h, .01f)
        val edge = requireNotNull(FrameCornerEdit.handleAt(grid, .481f, .3f, 10f, 5f, w, h))
        assertEquals(topLeft.id, edge.frameId); assertTrue(edge.edge)
        assertEquals(480f, topLeft.x(edge.index) * w, .01f); assertEquals(480f, topLeft.x((edge.index + 1) % topLeft.count) * w, .01f)
        assertNull(FrameCornerEdit.handleAt(grid, .3f, .3f, 10f, 5f, w, h))

        // Dragging that edge 50 right moves the top-right frame's left edge, not the frames below.
        val moved = FrameCornerEdit.moved(grid, edge, .05f, 0f, 62f, w, h)
        assertArrayEquals(floatArrayOf(100f, 100f, 530f, 480f), bounds(moved[0]), .05f)
        assertArrayEquals(floatArrayOf(570f, 100f, 900f, 480f), bounds(moved.first { it.id == topRight.id }), .05f)
        assertEquals(bottomLeft, moved.first { it.id == bottomLeft.id })
        assertEquals(grid[3], moved[3])

        // Dragging the shared corner moves the corners of all four frames meeting there.
        val all = FrameCornerEdit.moved(grid, corner, .02f, .02f, 62f, w, h)
        assertTrue(all.indices.all { all[it] != grid[it] })
    }
}
