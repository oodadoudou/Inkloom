package app.inkloom.pixel

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelFiltersTest {
    private val r = 0xFFFF0000.toInt()
    private val k = 0xFF000000.toInt()
    private val o = 0

    private fun run(kind: PixelFilters.Kind, pixels: IntArray, width: Int, mask: BooleanArray? = null, size: Int = 2) =
        PixelFilters.apply(kind, pixels, width, pixels.size / width, mask, k, size)

    @Test fun outlineSurroundsShapesStraightOnOnly() {
        val out = run(PixelFilters.Kind.OUTLINE, intArrayOf(o, o, o, o, r, o, o, o, o), 3)
        assertArrayEquals(intArrayOf(o, k, o, k, r, k, o, k, o), out)
    }

    @Test fun selOutUsesADarkerShadeOfTheFill() {
        val out = run(PixelFilters.Kind.SEL_OUT, intArrayOf(o, r, o), 3)
        assertEquals(r, out[1])
        assertTrue("darker red, not black", out[0] != k && (out[0] ushr 16 and 255) in 100..200 && out[0] and 0xFFFF == 0)
    }

    @Test fun cleanupClearsLonePixelsOnly() {
        val out = run(PixelFilters.Kind.CLEANUP, intArrayOf(r, o, o, o, o, o, o, r, r), 3)
        assertArrayEquals(intArrayOf(o, o, o, o, o, o, o, r, r), out)
    }

    @Test fun thickenAndMosaicStayWholePixels() {
        val thick = run(PixelFilters.Kind.THICKEN, intArrayOf(o, o, o, o, r, o, o, o, o), 3)
        assertEquals(5, thick.count { it == r })
        val mosaic = run(PixelFilters.Kind.MOSAIC, intArrayOf(r, r, k, r), 2)
        assertArrayEquals(intArrayOf(r, r, r, r), mosaic)
        assertTrue((thick + mosaic).all { it ushr 24 == 0 || it ushr 24 == 255 })
    }

    @Test fun cleanJaggiesDropsTheDoubledCornerOfAStep() {
        // A one-pixel line stepping down-right with a doubled corner at (1, 0).
        val pixels = intArrayOf(
            r, r, o, o,
            o, r, r, o,
            o, o, r, r,
            o, o, o, o)
        val out = run(PixelFilters.Kind.CLEAN_JAGGIES, pixels, 4)
        assertTrue("fewer pixels after cleaning", out.count { it == r } < pixels.count { it == r })
    }

    @Test fun aSelectionLimitsWhatChanges() {
        val mask = booleanArrayOf(true, true, false, true, true, false, true, true, false)
        val out = run(PixelFilters.Kind.OUTLINE, intArrayOf(o, o, o, o, r, o, o, o, o), 3, mask)
        assertEquals(o, out[5])
        assertEquals(k, out[3])
    }

    @Test fun rotSpriteTurnsExactlyByQuarterTurnsAndAddsNoColours() {
        // An L in a 6 × 6 picture.
        val l = IntArray(36).also { p -> for (y in 1..4) p[y * 6 + 1] = r; for (x in 1..3) p[4 * 6 + x] = k }
        val quarter = PixelFilters.rotSprite(l, 6, 6, null, 90f)
        val expected = IntArray(36).also { out -> for (y in 0 until 6) for (x in 0 until 6) out[x * 6 + (5 - y)] = l[y * 6 + x] }
        assertArrayEquals("90° is a clean quarter turn", expected, quarter)
        val turned = PixelFilters.rotSprite(l, 6, 6, null, 30f)
        assertTrue("only the drawing's colours", turned.all { it == 0 || it == r || it == k })
        assertTrue("nothing lost entirely", turned.count { it != 0 } >= 5)
        assertArrayEquals("0° changes nothing", l, PixelFilters.rotSprite(l, 6, 6, null, 0f))
    }
}
