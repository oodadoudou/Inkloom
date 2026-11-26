package app.inkloom.engine.v5.selection

import app.inkloom.engine.v5.fill.EncloseFill
import org.junit.Assert.assertEquals
import org.junit.Test

class ShrinkSelectionTest {
    private val side = 40
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun ring(background: Int = 0) = IntArray(side * side) { at ->
        val x = at % side; val y = at / side
        val onRing = (x in 10..20 && (y == 10 || y == 20)) || (y in 10..20 && (x == 10 || x == 20))
        if (onRing) black else background
    }

    /** A lasso around everything but a 2 px margin. */
    private fun lasso(margin: Int = 2) = ByteArray(side * side) { at ->
        val x = at % side; val y = at / side
        if (x in margin until side - margin && y in margin until side - margin) 255.toByte() else 0
    }

    private fun ByteArray.at(x: Int, y: Int) = this[y * side + x].toInt() and 0xff

    @Test fun shrinksOntoTheClosedShapeAndItsLines() {
        val result = ShrinkSelection.compute(ring(), side, side, lasso())
        assertEquals(255, result.at(10, 15)) // line
        assertEquals(255, result.at(15, 15)) // enclosed inside
        assertEquals(0, result.at(5, 5)) // empty space reaching the lasso
        assertEquals(0, result.at(30, 30))
    }

    @Test fun anOpenShapeKeepsOnlyItsLines() {
        val open = ring().also { it[10 * side + 15] = 0 }
        val result = ShrinkSelection.compute(open, side, side, lasso())
        assertEquals(255, result.at(10, 15))
        assertEquals(0, result.at(15, 15))
        // Closing small gaps closes it again.
        assertEquals(255, ShrinkSelection.compute(open, side, side, lasso(), closeGapPixels = 2).at(15, 15))
    }

    @Test fun contentOutsideTheLassoIsLeftOut() {
        val result = ShrinkSelection.compute(ring(), side, side, ByteArray(side * side) { at ->
            if (at % side < 18) 255.toByte() else 0
        })
        assertEquals(255, result.at(10, 15))
        assertEquals(0, result.at(20, 15))
        // The ring is cut by the lasso, so its inside reaches the lasso's edge.
        assertEquals(0, result.at(15, 15))
    }

    @Test fun scansReadDarkInkOnWhitePaper() {
        val result = ShrinkSelection.compute(ring(white), side, side, lasso(), EncloseFill.LineRule.INK)
        assertEquals(255, result.at(15, 15))
        assertEquals(255, result.at(20, 12))
        assertEquals(0, result.at(5, 5))
    }
}
