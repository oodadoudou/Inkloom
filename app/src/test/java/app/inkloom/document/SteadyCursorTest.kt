package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SteadyCursorTest {
    @Test fun tinyJitteringHoverDeltasDoNotTurnTheCursor() {
        // A hovering pen never gives a "direction of line" cursor a turn: it shows the tip's own angle.
        assertEquals(0f, StrokeDirectionTracker.dynamicRotation(followsStylus = false, followsStroke = true, drawing = false, 0f, 73f), 0f)
        // While drawing, a held direction survives sub-pixel tremor.
        val tracker = StrokeDirectionTracker()
        tracker.update(100f, 100f)
        val heading = tracker.update(120f, 100f)!!
        val jitter = listOf(.4f to -.3f, -.5f to .4f, .3f to .5f, -.2f to -.6f, .6f to .1f)
        jitter.forEach { (dx, dy) -> assertEquals(heading, tracker.update(120f + dx, 100f + dy)!!, 0f) }
        // A still hand's orientation noise stays inside the dead zone.
        val orientation = CursorAngleFilter()
        val start = orientation.update(30f)
        listOf(31.5f, 28.2f, 33f, 29f, 30.8f).forEach { assertEquals(start, orientation.update(it), 0f) }
    }

    @Test fun aRealTurnStillComesThrough() {
        val orientation = CursorAngleFilter()
        orientation.update(0f)
        var shown = 0f
        repeat(12) { shown = orientation.update(90f) }
        assertTrue(abs(shown - 90f) < 5f)
        val tracker = StrokeDirectionTracker()
        assertNull(tracker.update(0f, 0f))
        tracker.update(10f, 0f)
        var down = 0f
        for (i in 1..12) down = tracker.update(10f, i * 10f)!!
        assertTrue(abs(down - 90f) < 8f)
    }
}
