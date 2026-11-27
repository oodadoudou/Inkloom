package app.inkloom.engine.v5.fill

import app.inkloom.settings.FillExpansionShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BucketRegionTest {
    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val grey = 0xFF808080.toInt()

    private fun page(width: Int, height: Int, ink: (Int, Int) -> Int?) =
        IntArray(width * height) { ink(it % width, it / width) ?: white }

    @Test fun withConnectedPixelsOffOneTapFillsEveryAreaOfThatColour() {
        // Two boxes cut apart by a black wall.
        val pixels = page(20, 10) { x, _ -> if (x == 10) black else null }
        val connected = BucketRegion.mask(pixels, 20, 10, 2, 5, BucketRegion.Options(tolerance = 10))!!
        assertFalse(connected[5 * 20 + 15])
        val everywhere = BucketRegion.mask(pixels, 20, 10, 2, 5, BucketRegion.Options(tolerance = 10, connectedOnly = false))!!
        assertTrue(everywhere[5 * 20 + 15])
        assertFalse("the wall is another colour", everywhere[5 * 20 + 10])
    }

    @Test fun fillNarrowAreasReachesATipThinnerThanTheGap() {
        // A 30x20 area with a 1 px wide, 6 px long tip going up from its top edge (a hair end).
        val width = 40
        val height = 30
        val pixels = page(width, height) { x, y ->
            val inArea = x in 5..34 && y in 10..29
            val inTip = x == 20 && y in 4..9
            if (inArea || inTip) null else black
        }
        val options = BucketRegion.Options(tolerance = 10, closeGapPixels = 4)
        val plain = BucketRegion.mask(pixels, width, height, 20, 20, options)!!
        assertTrue(plain[20 * width + 20])
        assertFalse("close gap alone stops at the neck", plain[5 * width + 20])
        val narrow = BucketRegion.mask(pixels, width, height, 20, 20, options.copy(narrowAreas = true))!!
        assertTrue("the tip is filled to its end", (4..9).all { narrow[it * width + 20] })
        assertFalse(narrow[5 * width + 21])
    }

    @Test fun fillNarrowAreasDoesNotSpillThroughAGapIntoTheNextArea() {
        // Two areas joined by a 2 px opening in the wall: the opening is a gap, not a narrow area.
        val width = 30
        val height = 20
        val pixels = page(width, height) { x, y -> if (x == 15 && y !in 9..10) black else null }
        val narrow = BucketRegion.mask(pixels, width, height, 5, 10,
            BucketRegion.Options(tolerance = 10, closeGapPixels = 4, narrowAreas = true))!!
        assertTrue(narrow[10 * width + 5])
        assertFalse("the area past the gap stays empty", narrow[10 * width + 25])
    }

    @Test fun toDarkestPixelEndsTheFillUnderTheMiddleOfTheLine() {
        // A soft 5 px line: grey, darker, black centre at x = 12, darker, grey.
        val shades = mapOf(10 to grey, 11 to 0xFF404040.toInt(), 12 to black, 13 to 0xFF404040.toInt(), 14 to grey)
        val pixels = page(25, 5) { x, _ -> shades[x] }
        val mask = BucketRegion.mask(pixels, 25, 5, 2, 2,
            BucketRegion.Options(tolerance = 10, areaScalingPixels = 8, shape = FillExpansionShape.DARKEST))!!
        assertTrue("no light rim: the fill covers the line's soft edge", (0..12).all { mask[2 * 25 + it] })
        assertFalse("and stops at its darkest pixel", mask[2 * 25 + 13])
        assertFalse(mask[2 * 25 + 20])
    }

    @Test fun transparentPixelsMatchByAlphaWhateverTheirColour() {
        assertEquals(0, BucketRegion.difference(0x00FF0000, 0))
        assertEquals(255, BucketRegion.difference(black, 0))
    }
}
