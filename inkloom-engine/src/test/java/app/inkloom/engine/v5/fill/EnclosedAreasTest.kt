package app.inkloom.engine.v5.fill

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EnclosedAreasTest {
    private val black = 0xFF000000.toInt()
    private val red = 0xFFFF0000.toInt()
    private val width = 40
    private val height = 30

    /** A box of 1 px lines with its corners at 8,8 and 20,20, on an empty layer. */
    private fun box(x: Int, y: Int): Boolean = (x in 8..20 && (y == 8 || y == 20)) || (y in 8..20 && (x == 8 || x == 20))
    private fun page(ink: (Int, Int) -> Int) = IntArray(width * height) { ink(it % width, it / width) }
    private fun outline(left: Int, top: Int, right: Int, bottom: Int) =
        ByteArray(width * height) { if (it % width in left..right && it / width in top..bottom) -1 else 0 }
    private fun BooleanArray.at(x: Int, y: Int) = this[y * width + x]
    private val transparent = EnclosedAreas.Options(EnclosedAreas.Match.TRANSPARENT)

    @Test fun aLooseLoopTakesWhatTheLinesCloseAndNotTheOpenPage() {
        val found = EnclosedAreas.compute(page { x, y -> if (box(x, y)) black else 0 }, width, height, outline(4, 4, 25, 25), transparent)
        assertTrue(found.at(14, 14))
        assertFalse("the page round the box goes on past the loop", found.at(5, 5))
        assertFalse("the line itself", found.at(8, 14))
        assertFalse(found.at(30, 14))
    }

    @Test fun anAreaTheLoopCutsIsLeftOut() {
        val found = EnclosedAreas.compute(page { x, y -> if (box(x, y)) black else 0 }, width, height, outline(4, 4, 14, 25), transparent)
        assertTrue(found.none { it })
    }

    @Test fun aGapInTheLineLeaksUnlessItIsClosed() {
        val pixels = page { x, y -> if (box(x, y) && !(y == 8 && x in 13..14)) black else 0 }
        val loop = outline(4, 4, 25, 25)
        assertFalse(EnclosedAreas.compute(pixels, width, height, loop, transparent).at(14, 14))
        val closed = EnclosedAreas.compute(pixels, width, height, loop, transparent.copy(closeGapPixels = 4))
        assertTrue(closed.at(14, 14))
        assertFalse(closed.at(5, 5))
    }

    @Test fun coloursAndDrawnAreasAreTakenWhole() {
        val pixels = page { x, y -> if (x in 9..19 && y in 9..19) red else if (box(x, y)) black else 0 }
        val loop = outline(4, 4, 25, 25)
        val colours = EnclosedAreas.compute(pixels, width, height, loop, EnclosedAreas.Options(EnclosedAreas.Match.COLOR, tolerance = 10))
        assertTrue(colours.at(14, 14) && colours.at(8, 14))
        assertFalse(colours.at(5, 5))
        val drawn = EnclosedAreas.compute(pixels, width, height, loop, EnclosedAreas.Options(EnclosedAreas.Match.OPAQUE))
        assertTrue(drawn.at(14, 14) && drawn.at(8, 8))
        assertFalse(drawn.at(5, 5))
    }

    @Test fun whatIsSelectedAlreadyIsNotTakenAndTheResultGrows() {
        val pixels = page { x, y -> if (box(x, y)) black else 0 }
        val loop = outline(4, 4, 25, 25)
        val blocked = BooleanArray(width * height) { it % width < 14 }
        assertFalse(EnclosedAreas.compute(pixels, width, height, loop, transparent, blocked).at(12, 14))
        assertTrue(EnclosedAreas.compute(pixels, width, height, loop, transparent, blocked).at(16, 14))
        val grown = EnclosedAreas.compute(pixels, width, height, loop, transparent.copy(expandPixels = 2))
        assertTrue(grown.at(7, 14))
        assertFalse(grown.at(5, 14))
    }
}
