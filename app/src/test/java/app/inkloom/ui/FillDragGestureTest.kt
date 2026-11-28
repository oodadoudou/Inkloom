package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FillDragGestureTest {
    /** Ten 10 px wide columns side by side, each a closed area, with a 1 px wall at every tenth x. */
    private fun columnFill(calls: MutableList<Int>): (Int, Int) -> FillDragGesture.Coverage? = { x, _ ->
        if (x % 10 == 9) null else {
            val column = x / 10
            calls += column
            FillDragGesture.Coverage(ByteArray(9 * 20) { -1 }, column * 10, 0, 9, 20)
        }
    }

    @Test fun aDragAcrossTenAreasFillsEachOnceIntoOneMask() {
        val calls = mutableListOf<Int>()
        val drag = FillDragGesture(100, 20)
        val fill = columnFill(calls)
        drag.extend(3, 10, fill = fill)
        // Pen moves arrive far apart; every area between them is still passed over.
        drag.extend(48, 11, fill = fill)
        drag.extend(97, 9, fill = fill)
        assertEquals((0..9).toList(), calls)
        assertTrue((0..9).all { drag.coverageAt(it * 10 + 4, 10) == 255 })
        assertEquals("the walls stay empty", 0, drag.coverageAt(19, 10))
        assertEquals(0, drag.left)
        assertEquals(98, drag.right)
        val mask = drag.maskPixels()
        assertEquals(99 * 20, mask.size)
        assertEquals(0xFFFFFFFF.toInt(), mask[10 * 99 + 4])
        assertEquals(0, mask[10 * 99 + 9])
    }

    @Test fun aTapFillsOnlyTheAreaUnderIt() {
        val calls = mutableListOf<Int>()
        val drag = FillDragGesture(100, 20)
        assertTrue(drag.isFresh)
        assertTrue(drag.extend(55, 5, fill = columnFill(calls)))
        assertEquals(listOf(5), calls)
        assertFalse(drag.isFresh)
        assertEquals(0, drag.coverageAt(44, 5))
    }

    @Test fun withSnapToSymmetryRulerATapFillsTheMirroredAreaToo() {
        val calls = mutableListOf<Int>()
        val drag = FillDragGesture(100, 20)
        drag.extend(15, 10, mirror = { x, y -> listOf(99 - x to y) }, fill = columnFill(calls))
        assertEquals("the touched column and its mirror", listOf(1, 8), calls)
        assertEquals(255, drag.coverageAt(84, 10))
    }
}
