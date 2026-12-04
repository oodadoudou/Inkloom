package app.inkloom.ui

import app.inkloom.document.AdvancedFillTarget
import app.inkloom.settings.AutoSelectExtras
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShrinkSelectionTargetTest {
    private val size = 40
    private val black = 0xFF000000.toInt()
    private val red = 0xFFFF0000.toInt()

    /** A black square outline from 10 to 29, its inside red in the left half and empty in the right. */
    private val drawing = IntArray(size * size) { i ->
        val x = i % size; val y = i / size
        when {
            (x == 10 || x == 29) && y in 10..29 || (y == 10 || y == 29) && x in 10..29 -> black
            x in 11..19 && y in 11..28 -> red
            else -> 0
        }
    }
    private val lasso = ByteArray(size * size) { i -> if (i % size in 3..36 && i / size in 3..36) 255.toByte() else 0 }

    private fun count(mask: ByteArray) = mask.count { it.toInt() != 0 }

    @Test
    fun shrinkSelectionClosesOntoTheSquareAndAreaScalingGrowsIt() {
        val plain = ShrinkSelectionTarget.coverage(drawing, size, size, lasso, scanned = false, closeGap = 0, scalingPixels = 0, extras = AutoSelectExtras())
        assertEquals(20 * 20, count(plain))
        val grown = ShrinkSelectionTarget.coverage(drawing, size, size, lasso, scanned = false, closeGap = 0, scalingPixels = 2, extras = AutoSelectExtras())
        assertTrue(count(grown) >= 24 * 24 - 4 * 4)
    }

    @Test
    fun aTransparentTargetSelectsOnlyTheEmptyPartOfTheClosedArea() {
        val transparent = ShrinkSelectionTarget.coverage(drawing, size, size, lasso, scanned = false, closeGap = 0, scalingPixels = 0,
            extras = AutoSelectExtras(shrinkTarget = AdvancedFillTarget.TRANSPARENT, shrinkTolerance = 0f))
        val selected = (0 until size * size).filter { transparent[it].toInt() != 0 }
        assertTrue(selected.isNotEmpty())
        assertTrue("Only the empty right half", selected.all { it % size in 20..28 && it / size in 11..28 })
    }
}
