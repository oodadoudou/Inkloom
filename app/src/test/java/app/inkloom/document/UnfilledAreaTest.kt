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
}
