package app.inkloom.engine.v5.selection

import app.inkloom.document.StrokePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class PolylineSelectionTest {
    private val near: (StrokePoint, StrokePoint) -> Boolean = { a, b -> hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) <= .02 }
    private val a = StrokePoint(.1f, .1f)
    private val b = StrokePoint(.5f, .1f)
    private val c = StrokePoint(.5f, .5f)

    private fun PolylineSelection.taps(vararg points: Pair<StrokePoint, Long>): Pair<PolylineSelection, List<StrokePoint>?> {
        var state = this; var closed: List<StrokePoint>? = null
        points.forEach { (point, at) -> val tap = state.tap(point, at, near); state = tap.next; closed = closed ?: tap.closed }
        return state to closed
    }

    @Test fun tapsPlaceCornersAndTheFirstCornerCloses() {
        val (state, open) = PolylineSelection().taps(a to 0, b to 1000, c to 2000)
        assertNull(open)
        assertEquals(listOf(a, b, c), state.corners)
        val (after, closed) = state.taps(StrokePoint(.105f, .1f) to 3000)
        assertEquals(listOf(a, b, c), closed)
        assertTrue(after.corners.isEmpty())
    }

    @Test fun doubleTapClosesAtTheLastCorner() {
        val (state, closed) = PolylineSelection().taps(a to 0, b to 1000, c to 2000, StrokePoint(.501f, .5f) to 2200)
        assertEquals(listOf(a, b, c), closed)
        assertTrue(state.corners.isEmpty())
    }

    @Test fun fewerThanThreeCornersNeverClose() {
        val (state, closed) = PolylineSelection().taps(a to 0, b to 1000, b to 1100, a to 2000)
        assertNull(closed)
        // The quick second tap on b adds nothing; a is not yet a closing point with two corners.
        assertEquals(listOf(a, b, a), state.corners)
    }

    @Test fun aSlowRepeatTapAddsNoCornerAndHoverIsOnlyPreview() {
        val (state, closed) = PolylineSelection().taps(a to 0, b to 1000, c to 2000, c to 5000)
        assertNull(closed)
        assertEquals(listOf(a, b, c), state.corners)
        val pen = StrokePoint(.2f, .6f)
        assertEquals(listOf(a, b, c, pen), state.hovering(pen).preview)
        assertEquals(listOf(a, b, c), state.hovering(pen).withoutHover().preview)
    }
}
