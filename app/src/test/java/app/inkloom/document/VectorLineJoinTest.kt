package app.inkloom.document

import app.inkloom.document.VectorEditFixtures.assertNear
import app.inkloom.document.VectorEditFixtures.dense
import app.inkloom.document.VectorEditFixtures.frame
import app.inkloom.document.VectorEditFixtures.path
import app.inkloom.document.VectorEditFixtures.pixels
import app.inkloom.document.VectorEditFixtures.px
import app.inkloom.document.VectorEditFixtures.py
import app.inkloom.document.VectorEditFixtures.width
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class VectorLineJoinTest {
    private fun ascending(stroke: VectorStroke) = (1 until stroke.pointCount).all { px(stroke, it) >= px(stroke, it - 1) }

    @Test fun connectJoinsTheTwoEndsTheGestureBridges() {
        val a = dense(20f, 50f, 90f, 50f, id = "a")
        val b = dense(110f, 50f, 180f, 50f, id = "b")
        val top = dense(20f, 10f, 180f, 10f, id = "top")
        val joined = VectorLineJoin.connect(VectorLayerContent(listOf(a, b, top)), frame, path(88f, 50f, 112f, 50f), 6f)
        assertEquals(listOf("a", "top"), joined.strokes.map { it.id })
        val line = joined.strokes[0]
        assertEquals(a.pointCount + b.pointCount, line.pointCount)
        assertNear(20f, px(line, 0)); assertNear(180f, px(line, line.pointCount - 1))
        assertTrue(ascending(line))
        assertSame(top, joined.strokes[1])
    }

    @Test fun connectTurnsLinesToMeetEndToEnd() {
        val a = dense(90f, 50f, 20f, 50f, id = "a")
        val b = dense(180f, 50f, 110f, 50f, id = "b")
        val line = VectorLineJoin.connect(VectorLayerContent(listOf(a, b)), frame, path(90f, 50f, 110f, 50f), 6f).strokes.single()
        assertEquals("a", line.id)
        assertNear(20f, px(line, 0)); assertNear(180f, px(line, line.pointCount - 1))
        assertTrue(ascending(line))
    }

    @Test fun connectKeepsBothLinesWidths() {
        val thin = dense(20f, 50f, 90f, 50f, diameter = 2f)
        val thick = dense(110f, 50f, 180f, 50f, diameter = 6f)
        val line = VectorLineJoin.connect(VectorLayerContent(listOf(thin, thick)), frame, path(90f, 50f, 110f, 50f), 6f).strokes.single()
        assertNear(4f, width(line, 0), .1f)
        assertNear(12f, width(line, line.pointCount - 1), .1f)
    }

    @Test fun connectNeedsBothEndsUnderTheGesture() {
        val content = VectorLayerContent(listOf(dense(20f, 50f, 90f, 50f), dense(110f, 50f, 180f, 50f)))
        assertSame(content, VectorLineJoin.connect(content, frame, path(80f, 80f, 120f, 80f), 6f))
        assertSame(content, VectorLineJoin.connect(content, frame, path(88f, 50f, 95f, 50f), 6f))
    }

    @Test fun connectDropsADuplicatePointWhereEndsMeet() {
        val a = dense(20f, 50f, 100f, 50f)
        val b = dense(100f, 50f, 180f, 50f)
        val line = VectorLineJoin.connect(VectorLayerContent(listOf(a, b)), frame, path(95f, 50f, 105f, 50f), 6f).strokes.single()
        assertEquals(a.pointCount + b.pointCount - 1, line.pointCount)
    }

    @Test fun redrawReplacesThePartBetweenTheGestureEnds() {
        val stroke = dense(20f, 50f, 180f, 50f, step = 10f)
        val content = VectorLayerContent(listOf(stroke))
        for (gesture in listOf(path(60f, 50f, 80f, 40f, 100f, 40f, 120f, 50f), path(120f, 50f, 100f, 40f, 80f, 40f, 60f, 50f))) {
            val line = VectorLineJoin.redraw(content, frame, gesture, 6f).strokes.single()
            assertEquals(stroke.id, line.id)
            val points = pixels(line)
            assertNear(20f, points.first().first); assertNear(180f, points.last().first)
            assertTrue("the new path is in the line", points.any { abs(it.first - 100f) < .01f && abs(it.second - 40f) < .01f })
            assertFalse("the old middle is gone", points.any { it.first > 61f && it.first < 119f && abs(it.second - 50f) < .01f })
            assertTrue(ascending(line))
        }
    }

    @Test fun redrawFromALineOutwardsReplacesTheEndItHeadsFor() {
        val stroke = dense(20f, 50f, 180f, 50f, step = 10f)
        val content = VectorLayerContent(listOf(stroke))
        val tail = VectorLineJoin.redraw(content, frame, path(100f, 50f, 130f, 30f, 150f, 20f), 6f).strokes.single()
        assertNear(20f, px(tail, 0)); assertNear(150f, px(tail, tail.pointCount - 1)); assertNear(20f, py(tail, tail.pointCount - 1))
        assertFalse(pixels(tail).any { it.first > 101f && abs(it.second - 50f) < .01f })
        val head = VectorLineJoin.redraw(content, frame, path(100f, 50f, 70f, 30f, 50f, 20f), 6f).strokes.single()
        assertNear(50f, px(head, 0)); assertNear(20f, py(head, 0)); assertNear(180f, px(head, head.pointCount - 1))
        assertFalse(pixels(head).any { it.first < 99f && abs(it.second - 50f) < .01f })
    }

    @Test fun redrawFixEndKeepsTheChosenEndsInPlace() {
        val content = VectorLayerContent(listOf(dense(20f, 50f, 180f, 50f, step = 10f)))
        val gesture = path(100f, 50f, 130f, 30f, 150f, 20f)
        val either = VectorLineJoin.redraw(content, frame, gesture, 6f, app.inkloom.settings.PinchEnds.FIX_ONE).strokes.single()
        assertNear(20f, px(either, 0)); assertNear(150f, px(either, either.pointCount - 1))
        val both = VectorLineJoin.redraw(content, frame, gesture, 6f, app.inkloom.settings.PinchEnds.FIX_BOTH).strokes.single()
        assertNear(20f, px(both, 0)); assertNear(180f, px(both, both.pointCount - 1)); assertNear(50f, py(both, both.pointCount - 1))
        // Started at one end and drawn past the other: Fix either end keeps the far end, Free moves both.
        val across = path(20f, 50f, 100f, 30f, 200f, 40f)
        val far = VectorLineJoin.redraw(content, frame, across, 6f, app.inkloom.settings.PinchEnds.FIX_ONE).strokes.single()
        assertNear(180f, px(far, far.pointCount - 1)); assertNear(50f, py(far, far.pointCount - 1))
        val free = VectorLineJoin.redraw(content, frame, across, 6f, app.inkloom.settings.PinchEnds.FREE).strokes.single()
        assertNear(200f, px(free, free.pointCount - 1))
    }

    @Test fun redrawKeepsTheLineWidthAndIgnoresFarGestures() {
        val points = (0..16).flatMap { listOf((20f + it * 10f) / 200f, .5f, if (it < 8) .2f else 1f) }
        val stroke = VectorStroke(points = points, colorArgb = 0, diameter = 4f, minimumPressureScale = 0f)
        val content = VectorLayerContent(listOf(stroke))
        val line = VectorLineJoin.redraw(content, frame, path(40f, 50f, 100f, 40f, 160f, 50f), 6f).strokes.single()
        val middle = (0 until line.pointCount).first { abs(px(line, it) - 100f) < .01f }
        assertTrue("width blends between the two ends", line.pressure(middle) > .2f && line.pressure(middle) < 1f)
        assertSame(content, VectorLineJoin.redraw(content, frame, path(40f, 90f, 160f, 90f), 6f))
    }
}
