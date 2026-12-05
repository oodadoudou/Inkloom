package app.inkloom.engine.v5.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Select dust finds the specks (or the small gaps) and nothing else; nothing is changed. */
class SelectDustTest {
    private val w = 20; private val h = 20

    private fun image(ink: (Int, Int) -> Boolean) = FloatArray(w * h * 4) { i ->
        val p = i / 4; val on = ink(p % w, p / w)
        if (i % 4 == 3) (if (on) 1f else 0f) else 0f
    }

    @Test fun specksAreSelectedAndLinesAreNot() {
        // A 2 px speck at (3, 3) and a long line along row 15.
        val rgba = image { x, y -> (x in 3..4 && y == 3) || (y == 15 && x in 1..18) }
        val before = rgba.copyOf()
        val mask = RasterDustFilter.dustMask(rgba, w, h, size = 5, ink = true)
        assertTrue(mask[3 * w + 3] && mask[3 * w + 4])
        assertFalse(mask[15 * w + 10])
        assertEquals(2, mask.count { it })
        assertTrue("nothing is changed", before.contentEquals(rgba))
    }

    @Test fun referOtherLayersKeepsASpeckThatTouchesTheirDrawing() {
        // Two specks; the one at (3, 14) touches a line drawn on another layer along row 15.
        val rgba = image { x, y -> (x in 3..4 && y == 3) || (x in 3..4 && y == 14) }
        val others = BooleanArray(w * h) { it / w == 15 && it % w in 1..18 }
        val rgbaCopy = rgba.copyOf()
        assertEquals(4, RasterDustFilter.dustMask(rgba, w, h, size = 5, ink = true).count { it })
        val referred = RasterDustFilter.dustMask(rgba, w, h, size = 5, ink = true, others = others)
        assertTrue(referred[3 * w + 3]); assertFalse(referred[14 * w + 3]); assertEquals(2, referred.count { it })
        RasterDustFilter.clean(rgbaCopy, w, h, size = 5, ink = true, fill = floatArrayOf(0f, 0f, 0f, 0f), others = others)
        assertEquals(0f, rgbaCopy[(3 * w + 3) * 4 + 3]); assertEquals(1f, rgbaCopy[(14 * w + 3) * 4 + 3])
    }

    @Test fun gapsAreSelectedInsideInk() {
        // Solid ink with a one-pixel hole at (10, 10).
        val rgba = image { x, y -> !(x == 10 && y == 10) }
        val mask = RasterDustFilter.dustMask(rgba, w, h, size = 3, ink = false)
        assertEquals(1, mask.count { it }); assertTrue(mask[10 * w + 10])
    }
}
