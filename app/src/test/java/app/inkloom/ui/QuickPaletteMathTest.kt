package app.inkloom.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickPaletteMathTest {
    @Test fun slicesRunClockwiseFromTheTop() {
        assertEquals(0, QuickPaletteMath.slice(0f, -60f, 8, 28f))
        assertEquals(2, QuickPaletteMath.slice(60f, 0f, 8, 28f))
        assertEquals(4, QuickPaletteMath.slice(0f, 60f, 8, 28f))
        assertEquals(6, QuickPaletteMath.slice(-60f, 0f, 8, 28f))
        assertEquals(1, QuickPaletteMath.slice(42f, -42f, 8, 28f))
        assertEquals(7, QuickPaletteMath.slice(-42f, -42f, 8, 28f))
    }

    @Test fun sliceBordersSplitHalfwayBetweenButtons() {
        // 22.5° either side of straight up belongs to the top slice.
        assertEquals(0, QuickPaletteMath.slice(20f, -60f, 8, 28f))
        assertEquals(0, QuickPaletteMath.slice(-20f, -60f, 8, 28f))
        assertEquals(1, QuickPaletteMath.slice(30f, -60f, 8, 28f))
    }

    @Test fun theMiddleChoosesNothing() {
        assertNull(QuickPaletteMath.slice(10f, -10f, 8, 28f))
        assertNull(QuickPaletteMath.slice(60f, 0f, 0, 28f))
    }

    @Test fun buttonsSitOnTheRingWhereTheirSlicesAre() {
        val (x0, y0) = QuickPaletteMath.position(0, 8)
        assertEquals(0f, x0, .01f); assertEquals(-QuickPaletteMath.RING_DP, y0, .01f)
        val (x2, y2) = QuickPaletteMath.position(2, 8)
        assertEquals(QuickPaletteMath.RING_DP, x2, .01f); assertEquals(0f, y2, .01f)
        (0 until 8).forEach { index ->
            val (x, y) = QuickPaletteMath.position(index, 8)
            assertEquals(index, QuickPaletteMath.slice(x, y, 8, QuickPaletteMath.DEAD_DP))
        }
    }

    @Test fun thePaletteIsPulledInsideTheArea() {
        val reach = QuickPaletteMath.REACH_DP
        assertEquals(reach to reach, QuickPaletteMath.centred(5f, 5f, 1000f, 800f))
        assertEquals(1000f - reach to 400f, QuickPaletteMath.centred(990f, 400f, 1000f, 800f))
        // An area smaller than the palette centres it.
        assertEquals(100f to 400f, QuickPaletteMath.centred(10f, 400f, 200f, 800f))
    }
}
