package app.inkloom.engine.v5.tools

import app.inkloom.settings.RasterFilterPreset
import app.inkloom.ui.rasterFilterNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterModesTest {
    /** A 7 × 7 straight-RGBA area: [ink] pixels black, the rest transparent. */
    private fun area(ink: (Int, Int) -> Boolean) = FloatArray(7 * 7 * 4).also { rgba ->
        for (y in 0 until 7) for (x in 0 until 7) if (ink(x, y)) { val o = (y * 7 + x) * 4; rgba[o + 3] = 1f }
    }
    private fun alphaAt(rgba: FloatArray, x: Int, y: Int) = rgba[(y * 7 + x) * 4 + 3]

    @Test fun `remove dust takes specks away to transparency or to white`() {
        val speck = area { x, y -> x == 3 && y == 3 }
        RasterDustFilter.clean(speck, 7, 7, 2, ink = true, fill = floatArrayOf(0f, 0f, 0f, 0f))
        assertEquals(0f, alphaAt(speck, 3, 3))
        val onWhite = area { x, y -> x == 3 && y == 3 }
        RasterDustFilter.clean(onWhite, 7, 7, 2, ink = true, fill = floatArrayOf(1f, 1f, 1f, 1f))
        assertEquals(1f, onWhite[(3 * 7 + 3) * 4])
    }

    @Test fun `a transparent gap fills with the drawing colour`() {
        val ring = area { x, y -> !(x == 3 && y == 3) }
        RasterDustFilter.clean(ring, 7, 7, 2, ink = false, fill = floatArrayOf(1f, 0f, 0f, 1f))
        assertEquals(1f, alphaAt(ring, 3, 3))
        assertEquals(1f, ring[(3 * 7 + 3) * 4])
    }

    @Test fun `narrowing with at least 1 pixel keeps a line's middle but not its edge`() {
        // A vertical line three pixels wide, x = 2..4.
        fun line(x: Int, y: Int) = x in 2..4
        // Narrowing by 2 would take the whole line; its middle column stays, its edges go.
        assertTrue(LineWidthRidge.keeps({ dx, dy -> line(3 + dx, 3 + dy) }, 2))
        assertFalse(LineWidthRidge.keeps({ dx, dy -> line(2 + dx, 3 + dy) }, 2))
    }

    @Test fun `quick filter looks change colour as named`() {
        val mono = QuickLooks.apply(QuickLook.MONOTONE, .8f, .2f, .1f)
        assertEquals(mono[0], mono[1]); assertEquals(mono[1], mono[2])
        val warm = QuickLooks.apply(QuickLook.WARM, .5f, .5f, .5f)
        assertTrue(warm[0] > warm[2])
    }

    @Test fun `every filter kind has its own name`() {
        assertEquals(RasterFilterPreset.LAST_KIND + 1, rasterFilterNames { en, _ -> en }.size)
        assertEquals("Ripple", rasterFilterNames { en, _ -> en }[RasterFilterPreset.RIPPLE_KIND])
    }
}
