package app.inkloom.pixel

import app.inkloom.model.SymmetryMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class PixelPageLeftoversTest {
    @Test fun sixWaySymmetryKeepsItsSixImagesOnPixelPages() {
        val mirror = PixelBrushes.mirror(SymmetryMode.RADIAL_6, .5f, .5f, 64, 64)
        val images = mutableListOf<Pair<Int, Int>>()
        mirror.forEach(52, 32, 64, 64) { x, y -> images += x to y }
        assertEquals(6, images.distinct().size)
        // Every image sits as far from the middle as the pixel drawn, to within a pixel.
        val r = hypot(52.5 - 32.0, 32.5 - 32.0)
        assertTrue(images.all { (x, y) -> abs(hypot(x + .5 - 32.0, y + .5 - 32.0) - r) <= 1.0 })
    }

    @Test fun otherLineCountsAreNoLongerDropped() {
        val images = mutableListOf<Pair<Int, Int>>()
        PixelBrushes.mirror(SymmetryMode.LINES, .5f, .5f, 64, 64, lines = 6).forEach(50, 30, 64, 64) { x, y -> images += x to y }
        assertTrue(images.distinct().size > 1)
    }

    @Test fun aBrushFromASelectionIsCutToWhatIsSelectedAndPainted() {
        val w = 10; val h = 10
        val pixels = IntArray(w * h) { i -> if (i % w in 2..4 && i / w in 3..5) 0xFFFF0000.toInt() else 0 }
        val pattern = BrushPattern.from(pixels, w, h) { x, y -> x in 3..8 && y in 0..9 }
        assertNotNull(pattern)
        assertEquals(2, pattern!!.width); assertEquals(3, pattern.height)
        assertTrue(pattern.cells.all { it.third == 0xFFFF0000.toInt() })
        assertNull(BrushPattern.from(pixels, w, h) { x, _ -> x > 7 })
    }
}
