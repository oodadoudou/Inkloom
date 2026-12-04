package app.inkloom.document

import app.inkloom.settings.FillExpansionShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvancedFillMaskTest {
    private val size = 20
    private val black = 0xFF000000.toInt()
    private val red = 0xFFE03030.toInt()
    private val all = ByteArray(size * size) { 255.toByte() }

    /** A black square outline from 5 to 14, a red dot inside at (9, 9), the rest transparent. */
    private fun drawing() = IntArray(size * size).also { px ->
        for (i in 5..14) { px[5 * size + i] = black; px[14 * size + i] = black; px[i * size + 5] = black; px[i * size + 14] = black }
        px[9 * size + 9] = red
    }

    private fun on(mask: ByteArray, x: Int, y: Int) = (mask[y * size + x].toInt() and 255) >= 128

    @Test fun `without closed area the target colour picks the pixels it names`() {
        val ref = drawing()
        val black = AdvancedFillMask.compute(ref, size, size, all, AdvancedFillMask.Options(target = AdvancedFillTarget.BLACK, antiAlias = false))
        assertTrue(on(black, 5, 9)); assertTrue(!on(black, 9, 9)); assertTrue(!on(black, 1, 1))
        val transparent = AdvancedFillMask.compute(ref, size, size, all, AdvancedFillMask.Options(target = AdvancedFillTarget.TRANSPARENT, antiAlias = false))
        assertTrue(on(transparent, 1, 1)); assertTrue(!on(transparent, 5, 9)); assertTrue(!on(transparent, 9, 9))
        val notBlack = AdvancedFillMask.compute(ref, size, size, all, AdvancedFillMask.Options(target = AdvancedFillTarget.OTHER_THAN_BLACK, antiAlias = false))
        assertTrue(on(notBlack, 9, 9)); assertTrue(!on(notBlack, 5, 9))
    }

    @Test fun `closed area fills inside the outline only, and only transparent skips the red dot`() {
        val ref = drawing()
        val closed = AdvancedFillMask.compute(ref, size, size, all, AdvancedFillMask.Options(closedArea = true, antiAlias = false, underLinePixels = 0))
        assertTrue(on(closed, 8, 8)); assertTrue(!on(closed, 1, 1))
        val clear = AdvancedFillMask.compute(ref, size, size, all,
            AdvancedFillMask.Options(target = AdvancedFillTarget.TRANSPARENT, closedArea = true, antiAlias = false, underLinePixels = 0))
        assertTrue(on(clear, 8, 8)); assertTrue(!on(clear, 9, 9))
        // Refer to image border: the canvas edge closes the area outside the outline too.
        val bordered = AdvancedFillMask.compute(ref, size, size, all, AdvancedFillMask.Options(closedArea = true, antiAlias = false,
            underLinePixels = 0, imageBorder = AdvancedFillMask.Edges(left = true, top = true, right = true, bottom = true)))
        assertTrue(on(bordered, 1, 1)); assertTrue(on(bordered, 8, 8))
    }

    @Test fun `area scaling grows and shrinks the fill by its pixels`() {
        val square = BooleanArray(size * size) { val x = it % size; val y = it / size; x in 8..11 && y in 8..11 }
        val grown = AdvancedFillMask.scale(square, size, size, 2, FillExpansionShape.RECTANGLE, IntArray(size * size))
        assertEquals(8 * 8, grown.count { it })
        val shrunk = AdvancedFillMask.scale(square, size, size, -1, FillExpansionShape.RECTANGLE, IntArray(size * size))
        assertEquals(2 * 2, shrunk.count { it })
        // Round corners cut the corner pixels a square grow keeps.
        val round = AdvancedFillMask.scale(square, size, size, 2, FillExpansionShape.ROUND, IntArray(size * size))
        assertTrue(round.count { it } < grown.count { it })
    }

    @Test fun `only targets offered by CSP for each mode`() {
        assertTrue(AdvancedFillTarget.OTHER_THAN_BLACK !in AdvancedFillTarget.offered(closedArea = true))
        assertTrue(AdvancedFillTarget.SURROUNDED_BY_BLACK !in AdvancedFillTarget.offered(closedArea = false))
    }
}
