package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class UnfilledAreaTest {
    private val w = 10
    private val white = 0xFFFFFFFF.toInt()
    /** Painted on the left half; the right half is still empty. */
    private val drawing = IntArray(w * w) { if (it % w < 5) 0xFF3366CC.toInt() else 0 }
    private val traced = IntArray(w * w) { white }

    @Test
    fun onlyThePixelsNothingIsPaintedOnAreFilled() {
        val out = UnfilledArea.coverage(traced, drawing, w, w, tolerance = 0f, growPixels = 0)
        assertEquals((0 until w * w).filter { it % w >= 5 }, (0 until w * w).filter { out[it] != 0 })
    }

    @Test
    fun theFillSlipsUnderTheColourBesideItButStaysInsideTheTracedArea() {
        val out = UnfilledArea.coverage(traced, drawing, w, w, tolerance = 0f, growPixels = 2)
        assertEquals((0 until w * w).filter { it % w >= 3 }, (0 until w * w).filter { out[it] != 0 })
        val narrow = IntArray(w * w) { if (it % w >= 4) white else 0 }
        val inside = UnfilledArea.coverage(narrow, drawing, w, w, tolerance = 0f, growPixels = 3)
        assertEquals((0 until w * w).filter { it % w >= 4 }, (0 until w * w).filter { inside[it] != 0 })
    }

    @Test
    fun closeGapStopsTheFillAtAGapInTheLine() {
        // A line down column 4 broken at rows 4 and 5.
        val line = IntArray(w * w) { if (it % w == 4 && it / w !in 4..5) 0xFF000000.toInt() else 0 }
        val open = UnfilledArea.coverage(traced, line, w, w, tolerance = 0f, growPixels = 0)
        assertEquals(white, open[4 * w + 4])
        val closed = UnfilledArea.coverage(traced, line, w, w, tolerance = 0f, growPixels = 2, closeGapPixels = 2)
        assertEquals(0, closed[4 * w + 4]); assertEquals(0, closed[5 * w + 4])
        assertEquals(white, closed[4 * w + 2])
    }
}
