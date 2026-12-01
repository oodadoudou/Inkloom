package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameGuttersTest {
    private val size = 1000f
    // Four frames in a 2 × 2 grid, a 20 px gutter down the middle and across.
    private val topLeft = FrameGeometry.rectangle(.1f, .1f, .49f, .49f).copy(id = "tl")
    private val topRight = FrameGeometry.rectangle(.51f, .1f, .9f, .49f).copy(id = "tr")
    private val bottomLeft = FrameGeometry.rectangle(.1f, .51f, .49f, .9f).copy(id = "bl")
    private val bottomRight = FrameGeometry.rectangle(.51f, .51f, .9f, .9f).copy(id = "br")
    private val frames = listOf(topLeft, topRight, bottomLeft, bottomRight)
    /** The right side of the top-left frame (corner 1 to corner 2). */
    private val rightSide = FrameHandle("tl", 1, edge = true)

    private fun leftOf(frames: List<ComicFrame>, id: String) = frames.first { it.id == id }.let { f -> (0 until f.count).minOf { f.x(it) } }

    @Test fun `keep gutters None moves only the dragged frame`() {
        val moved = FrameCornerEdit.moved(frames, rightSide, .05f, 0f, 30f, size, size, FrameGutterKeep.NONE)
        assertEquals(.51f, leftOf(moved, "tr"), 1e-4f)
    }

    @Test fun `horizontal and adjacent moves the frame across the gutter but not the row below`() {
        val moved = FrameCornerEdit.moved(frames, rightSide, .05f, 0f, 30f, size, size, FrameGutterKeep.HORIZONTAL_ADJACENT)
        assertEquals(.56f, leftOf(moved, "tr"), 1e-4f)
        assertEquals(.51f, leftOf(moved, "br"), 1e-4f)
    }

    @Test fun `keep gutters All shifts the whole gutter down the page`() {
        val moved = FrameCornerEdit.moved(frames, rightSide, .05f, 0f, 30f, size, size, FrameGutterKeep.ALL)
        assertEquals(.56f, leftOf(moved, "tr"), 1e-4f)
        assertEquals(.56f, leftOf(moved, "br"), 1e-4f)
    }

    @Test fun `a side triangle takes the side out to the page edge`() {
        // Corner 3 to corner 0 is the left side of the top-left frame.
        val extended = FrameCornerEdit.extendedToEdge(frames, "tl", 3, size, size)
        assertEquals(0f, leftOf(extended, "tl"), 0f)
        assertNull(FrameCornerEdit.outwardSide(extended.first { it.id == "tl" }, 3, size, size))
    }
}
