package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.assertNear
import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.line
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.pixels
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VectorLineShapeTest {
    /** A horizontal line at y 50 wobbling ±[wobble] pixels, a point every 5 pixels. */
    private fun wobbly(wobble: Float) = line(*FloatArray(66) { k -> val i = k / 2; if (k % 2 == 0) 20f + i * 5f else 50f + if (i % 2 == 0) wobble else -wobble })

    private fun deviation(stroke: VectorStroke) = (0 until stroke.pointCount).maxOf { abs(py(stroke, it) - 50f) }

    @Test fun simplifyDropsCollinearPointsButKeepsTheEnds() {
        val stroke = dense(20f, 50f, 180f, 50f)
        val simple = VectorLineShape.simplify(stroke, frame, path(10f, 50f, 190f, 50f), 6f, 1f)
        assertEquals(2, simple.pointCount)
        assertEquals(listOf(20f to 50f, 180f to 50f), pixels(simple).map { (x, y) -> Math.round(x).toFloat() to Math.round(y).toFloat() })
        assertEquals(stroke.id, simple.id)
    }

    @Test fun simplifyKeepsACornerAndRemovesSmallWobble() {
        val corner = line(*(0..10).flatMap { listOf(20f + it * 5f, 20f) }.toFloatArray(), *(1..10).flatMap { listOf(70f, 20f + it * 5f) }.toFloatArray())
        val simple = VectorLineShape.simplify(corner, frame, path(10f, 20f, 70f, 20f, 70f, 80f), 8f, 1f)
        assertEquals(listOf(20f to 20f, 70f to 20f, 70f to 70f), pixels(simple).map { (x, y) -> Math.round(x).toFloat() to Math.round(y).toFloat() })
        val smoothed = VectorLineShape.simplify(wobbly(.4f), frame, path(10f, 50f, 190f, 50f), 6f, 1f)
        assertEquals(2, smoothed.pointCount)
        assertTrue("a big wobble outlasts a small tolerance", VectorLineShape.simplify(wobbly(4f), frame, path(10f, 50f, 190f, 50f), 6f, 1f).pointCount > 20)
    }

    @Test fun simplifyOnlyTouchesTheBrushedPart() {
        val stroke = wobbly(.4f)
        val simple = VectorLineShape.simplify(stroke, frame, path(10f, 50f, 90f, 50f), 6f, 1f)
        val outside = { s: VectorStroke -> pixels(s).filter { it.first > 100f } }
        assertEquals(outside(stroke), outside(simple))
        assertTrue(simple.pointCount < stroke.pointCount)
    }

    @Test fun simplifyKeepsWidthChangesAndReturnsTheSameLineWhenUntouched() {
        val points = (0..10).flatMap { listOf((20f + it * 5f) / 200f, .5f, if (it == 5) .1f else 1f) }
        val pinched = VectorStroke(points = points, colorArgb = 0, diameter = 4f, minimumPressureScale = 0f)
        val simple = VectorLineShape.simplify(pinched, frame, path(10f, 50f, 90f, 50f), 6f, 1f)
        assertTrue("the thin point stays", (0 until simple.pointCount).any { simple.pressure(it) < .2f })
        val stroke = dense(20f, 50f, 180f, 50f)
        assertSame(stroke, VectorLineShape.simplify(stroke, frame, path(100f, 90f, 120f, 95f), 6f, 1f))
    }

    @Test fun simplifyToleranceGrowsWithStrength() {
        assertNear(.5f, VectorCorrection.simplifyTolerance(0f))
        assertNear(8f, VectorCorrection.simplifyTolerance(1f))
        assertTrue(VectorCorrection.simplifyTolerance(.3f) < VectorCorrection.simplifyTolerance(.6f))
    }

    @Test fun smoothFlattensWobbleUnderTheBrushAndKeepsTheEnds() {
        val stroke = wobbly(3f)
        val light = VectorLineShape.smooth(stroke, frame, path(10f, 50f, 190f, 50f), 20f, 0f)
        val strong = VectorLineShape.smooth(stroke, frame, path(10f, 50f, 190f, 50f), 20f, 1f)
        assertEquals(stroke.pointCount, strong.pointCount)
        val inner = { s: VectorStroke -> (1 until s.pointCount - 1).map { abs(py(s, it) - 50f) }.average() }
        assertTrue(inner(light) < 1.5)
        assertTrue(inner(strong) < inner(light))
        assertEquals(pixels(stroke).first(), pixels(strong).first())
        assertEquals(pixels(stroke).last(), pixels(strong).last())
        assertEquals(3f, deviation(strong), .01f)
    }

    @Test fun smoothLeavesFarPointsAndUntouchedLinesAlone() {
        val stroke = wobbly(3f)
        val smoothed = VectorLineShape.smooth(stroke, frame, path(10f, 50f, 60f, 50f), 10f, 1f)
        val far = { s: VectorStroke -> pixels(s).filter { it.first > 100f } }
        assertEquals(far(stroke), far(smoothed))
        assertSame(stroke, VectorLineShape.smooth(stroke, frame, path(100f, 95f, 120f, 95f), 10f, 1f))
    }

    @Test fun controlPointsAreTheCornersOfADenseLine() {
        val corner = line(*(0..10).flatMap { listOf(20f + it * 5f, 20f) }.toFloatArray(), *(1..10).flatMap { listOf(70f, 20f + it * 5f) }.toFloatArray())
        assertArrayEquals(intArrayOf(0, 10, 20), VectorLineShape.controlPoints(corner, frame))
        assertArrayEquals(intArrayOf(0), VectorLineShape.controlPoints(line(50f, 50f), frame))
    }

    @Test fun movingAControlPointBendsTheLineBetweenItsNeighbours() {
        val corner = line(*(0..10).flatMap { listOf(20f + it * 5f, 20f) }.toFloatArray(), *(1..10).flatMap { listOf(70f, 20f + it * 5f) }.toFloatArray())
        val other = dense(20f, 90f, 180f, 90f)
        val content = VectorLayerContent(listOf(corner, other))
        val moved = VectorLineShape.moveControlPoint(content, frame, path(71f, 21f, 81f, 31f), 6f)
        val bent = moved.strokes[0]
        assertSame(other, moved.strokes[1])
        assertNear(80f, px(bent, 10)); assertNear(30f, py(bent, 10))
        assertEquals(pixels(corner).first(), pixels(bent).first())
        assertEquals(pixels(corner).last(), pixels(bent).last())
        val halfway = py(bent, 5) - 20f
        assertTrue("points between follow part way", halfway > 0f && halfway < 10f)
        assertSame(content, VectorLineShape.moveControlPoint(content, frame, path(150f, 40f, 160f, 50f), 6f))
    }

    @Test fun movingAnEndControlPointMovesTheEndFully() {
        val stroke = dense(20f, 50f, 180f, 50f)
        val moved = VectorLineShape.moveControlPoint(VectorLayerContent(listOf(stroke)), frame, path(20f, 50f, 20f, 30f), 6f).strokes[0]
        assertNear(30f, py(moved, 0))
        assertNear(50f, py(moved, moved.pointCount - 1))
        assertEquals(stroke.id, moved.id)
    }
}
