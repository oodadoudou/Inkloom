package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.assertNear
import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import app.inkloom.document.VectorEditFixtures.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VectorLineWidthEditTest {
    private fun widthAt(stroke: VectorStroke, x: Float) = width(stroke, (0 until stroke.pointCount).minBy { abs(px(stroke, it) - x) })

    @Test fun strengthMapsToAWidthFactor() {
        assertNear(1f, VectorLineWidthEdit.factor(.5f))
        assertNear(3f, VectorLineWidthEdit.factor(1f))
        assertNear(1f / 3f, VectorLineWidthEdit.factor(0f))
        assertTrue(VectorLineWidthEdit.factor(.7f) > 1f)
    }

    @Test fun adjustThickensUnderTheBrushAndFadesToItsEdge() {
        val stroke = dense(20f, 50f, 180f, 50f, step = 40f, diameter = 2f)
        val thick = VectorLineWidthEdit.adjust(stroke, frame, path(100f, 30f, 100f, 70f), 12f, 2f)
        assertEquals(stroke.id, thick.id)
        assertTrue("the sparse line gains points under the brush", thick.pointCount > stroke.pointCount)
        assertNear(8f, widthAt(thick, 100f), .1f)
        val edge = widthAt(thick, 108f)
        assertTrue(edge > 4f && edge < 8f)
        assertNear(4f, widthAt(thick, 20f), .1f)
        assertNear(4f, widthAt(thick, 180f), .1f)
        (0 until thick.pointCount).forEach { assertNear(50f, py(thick, it), .01f) }
    }

    @Test fun adjustThinsWithAFactorBelowOne() {
        val stroke = dense(20f, 50f, 180f, 50f, diameter = 4f)
        val thin = VectorLineWidthEdit.adjust(stroke, frame, path(100f, 30f, 100f, 70f), 10f, .5f)
        assertNear(4f, widthAt(thin, 100f), .1f)
        assertNear(8f, widthAt(thin, 20f), .1f)
    }

    @Test fun adjustReturnsTheSameLineWhenNothingChanges() {
        val stroke = dense(20f, 50f, 180f, 50f)
        assertSame(stroke, VectorLineWidthEdit.adjust(stroke, frame, path(100f, 80f, 120f, 90f), 10f, 2f))
        assertSame(stroke, VectorLineWidthEdit.adjust(stroke, frame, path(100f, 30f, 100f, 70f), 10f, 1f))
    }

    @Test fun redrawSetsThePenWidthAtTheGesturePressure() {
        val stroke = dense(20f, 50f, 180f, 50f, diameter = 2f)
        val redrawn = VectorLineWidthEdit.redraw(stroke, frame, path(60f, 50f, 140f, 50f, pressure = .5f), 6f, 10f, 0f)
        assertNear(5f, widthAt(redrawn, 100f), .1f)
        assertNear(4f, widthAt(redrawn, 20f), .1f)
        val fixed = VectorLineWidthEdit.redraw(stroke, frame, path(60f, 50f, 140f, 50f, pressure = .2f), 6f, 10f, 1f)
        assertNear(10f, widthAt(fixed, 100f), .1f)
        assertSame(stroke, VectorLineWidthEdit.redraw(stroke, frame, path(60f, 90f, 140f, 90f), 6f, 10f, 0f))
    }

    @Test fun correctionAppliesEachModeThroughOneEntryPoint() {
        val a = dense(20f, 50f, 90f, 50f); val b = dense(110f, 50f, 180f, 50f)
        val content = VectorLayerContent(listOf(a, b))
        fun gesture(vararg xy: Float, amount: Float = 1f) = VectorCorrectionGesture(path(*xy), 6f, 6f, amount, 10f, 0f)
        assertEquals(1, VectorCorrection.apply(content, frame, CorrectLineMode.CONNECT, gesture(88f, 50f, 112f, 50f)).strokes.size)
        assertEquals(4, VectorCorrection.apply(content, frame, CorrectLineMode.SIMPLIFY, gesture(10f, 50f, 190f, 50f)).strokes.sumOf { it.pointCount })
        assertTrue(VectorCorrection.apply(content, frame, CorrectLineMode.ADJUST_WIDTH, gesture(50f, 40f, 50f, 60f)).strokes[0].diameter > a.diameter)
        assertNear(10f, widthAt(VectorCorrection.apply(content, frame, CorrectLineMode.REDRAW_WIDTH, gesture(40f, 50f, 60f, 50f)).strokes[0], 50f), .1f)
        assertNear(40f, py(VectorCorrection.apply(content, frame, CorrectLineMode.CONTROL_POINTS, gesture(90f, 50f, 90f, 40f)).strokes[0], a.pointCount - 1))
        assertTrue(VectorCorrection.apply(content, frame, CorrectLineMode.REDRAW_LINE, gesture(30f, 50f, 50f, 30f, 70f, 50f)).strokes[0].pointCount != a.pointCount)
        for (mode in CorrectLineMode.entries) assertSame(content, VectorCorrection.apply(content, frame, mode, gesture(100f, 95f, 120f, 95f)))
    }
}
