package app.inkloom.ui

import app.inkloom.document.FrameBorder
import app.inkloom.document.FrameGeometry
import app.inkloom.settings.AppSettings
import app.inkloom.settings.FrameCutShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's Cut border by polyline: the line's points and its own Gap divide the frame. */
class FrameCutShapeTest {
    @Test fun `a polyline division leaves its own gap between the pieces`() {
        val border = FrameBorder(listOf(FrameGeometry.rectangle(0f, 0f, 1f, 1f)))
        val line = listOf(.5f to -.1f, .5f to .5f, .5f to 1.1f)
        val after = framesAfter(border, FrameEditRequest.Cut(line, gap = 40f), AppSettings(), 1000f, 1000f)
        assertEquals(2, after.frames.size)
        val left = after.frames.minBy { f -> (0 until f.count).maxOf { f.x(it) } }
        val right = after.frames.maxBy { f -> (0 until f.count).minOf { f.x(it) } }
        val gap = ((0 until right.count).minOf { right.x(it) } - (0 until left.count).maxOf { left.x(it) }) * 1000f
        assertEquals(40f, gap, 1f)
    }

    @Test fun `a second tap on the last point finishes the line and a spline passes through its points`() {
        val cut = FrameCutLine()
        assertEquals(null, cut.tap(0f, 0f, 10f))
        assertEquals(null, cut.tap(100f, 50f, 10f))
        assertEquals(null, cut.tap(200f, 0f, 10f))
        val done = cut.tap(203f, 2f, 10f)!!
        assertEquals(3, done.size)
        val spline = FrameCutLine.line(FrameCutShape.SPLINE, done)
        assertTrue(spline.size > done.size)
        assertTrue(spline.any { kotlin.math.abs(it.first - 100f) < .01f && kotlin.math.abs(it.second - 50f) < .01f })
    }
}
