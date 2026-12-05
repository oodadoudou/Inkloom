package app.inkloom.ui

import app.inkloom.document.FrameBorder
import app.inkloom.document.FrameGeometry
import app.inkloom.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameObjectMoveScaleTest {
    private val left = FrameGeometry.rectangle(.1f, .1f, .4f, .5f)
    private val right = FrameGeometry.rectangle(.5f, .1f, .9f, .5f)
    private val border = FrameBorder(listOf(left, right))

    @Test fun draggingAFramesLineMovesThatWholeFrameAndNoOther() {
        val after = framesAfter(border, FrameEditRequest.Translate(left.id, .05f, .1f), AppSettings(), 1000f, 1000f)
        assertEquals(left.points.mapIndexed { i, v -> v + if (i % 2 == 0) .05f else .1f }, after.frames[0].points)
        assertEquals(right, after.frames[1])
    }

    @Test fun aBoxCornerScalesTheFrameAboutTheOppositeCorner() {
        // The bottom-right handle dragged out: the top-left corner stays.
        val after = framesAfter(border, FrameEditRequest.Scale(left.id, 2f, 1.5f, .1f, .1f), AppSettings(), 1000f, 1000f).frames[0]
        val xs = (0 until after.count).map(after::x); val ys = (0 until after.count).map(after::y)
        assertEquals(.1f, xs.min(), 1e-6f); assertEquals(.7f, xs.max(), 1e-6f)
        assertEquals(.1f, ys.min(), 1e-6f); assertEquals(.7f, ys.max(), 1e-6f)
    }
}
