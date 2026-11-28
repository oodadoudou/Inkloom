package app.inkloom.ui

import app.inkloom.document.FigureKind
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Bezier Direct draw figure: a tap places a corner, a drag pulls out a smooth anchor's handles. */
class FigureBezierTest {
    private val tap = 4f
    private fun bezier() = FigureToolController().apply { kind = FigureKind.BEZIER }

    private fun FigureToolController.place(x: Float, y: Float, handleX: Float = x, handleY: Float = y, time: Long) {
        down(x, y)
        if (handleX != x || handleY != y) move(handleX, handleY)
        up(handleX, handleY, time, tap)
    }

    @Test fun `tapped anchors make straight segments and a double tap ends the curve`() {
        val figure = bezier()
        figure.place(0f, 0f, time = 0L)
        figure.place(100f, 0f, time = 1_000L)
        figure.place(100f, 0f, time = 1_100L)
        assertNull("the double tap ended the curve", figure.draft)
        assertTrue(figure.draftPoints.isEmpty())
    }

    @Test fun `a dragged anchor bends the curve through both anchors`() {
        val figure = bezier()
        figure.place(0f, 0f, handleX = 0f, handleY = -60f, time = 0L)
        figure.place(100f, 0f, time = 1_000L)
        val outline = requireNotNull(figure.draft)
        assertEquals(0f, outline[0], 1e-3f); assertEquals(0f, outline[1], 1e-3f)
        assertEquals(100f, outline[outline.size - 2], 1e-3f); assertEquals(0f, outline[outline.size - 1], 1e-3f)
        // The handle pulled up, so the curve rises above the straight line between the anchors.
        assertTrue(outline.filterIndexed { i, _ -> i % 2 == 1 }.min() < -10f)
        val committed = figure.finishDraft() as FigureToolController.Step.Commit
        assertEquals(outline.size, committed.outline.size)
        assertTrue(figure.draftPoints.isEmpty())
    }

    @Test fun `a placed handle can be dragged again before the curve ends, and its anchor moved`() {
        val figure = bezier()
        figure.place(0f, 0f, handleX = 0f, handleY = -60f, time = 0L)
        figure.place(100f, 0f, time = 1_000L)
        // Drag the handle's end from (0, -60) down to (0, 60): the curve now bends the other way.
        figure.down(0f, -60f, pickRadius = 8f)
        figure.move(0f, 60f)
        figure.up(0f, 60f, 2_000L, tap)
        assertArrayEquals(floatArrayOf(0f, 60f, 0f, 0f), figure.draftHandles, 1e-3f)
        assertTrue(requireNotNull(figure.draft).filterIndexed { i, _ -> i % 2 == 1 }.max() > 10f)
        // Drag the second anchor; the curve still has two anchors and now ends where it was dropped.
        figure.down(100f, 0f, pickRadius = 8f)
        figure.move(120f, 30f)
        figure.up(120f, 30f, 3_000L, tap)
        assertArrayEquals(floatArrayOf(0f, 0f, 120f, 30f), figure.draftPoints, 1e-3f)
        val outline = requireNotNull(figure.draft)
        assertEquals(120f, outline[outline.size - 2], 1e-3f)
    }

    @Test fun `enter needs two anchors`() {
        val figure = bezier()
        figure.place(0f, 0f, time = 0L)
        assertNull(figure.finishDraft())
    }
}
