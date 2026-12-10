package app.inkloom.color

import org.junit.Assert.assertEquals
import org.junit.Test

class IntermediateColorTest {
    private val black = 0xff000000.toInt()
    private val white = 0xffffffff.toInt()

    @Test fun theBarRunsFromOneEndToTheOtherInLinearLight() {
        val red = 0xffe02020.toInt(); val blue = 0xff2040e0.toInt()
        assertEquals(red, ColorRelations.between(red, blue, 0f))
        assertEquals(blue, ColorRelations.between(red, blue, 1f))
        // Halfway between black and white is half the light, not the sRGB average.
        assertEquals(0xffbcbcbc.toInt(), ColorRelations.between(black, white, .5f))
        // Steps grow lighter all the way, and the bar stops at its ends.
        val greys = (0..10).map { ColorRelations.between(black, white, it / 10f) and 0xff }
        greys.zipWithNext().forEach { (a, b) -> assert(b > a) { "$greys" } }
        assertEquals(white, ColorRelations.between(black, white, 2f))
    }

    @Test fun theBarMatchesTheIntermediateGridAlongItsTopRow() {
        val start = 0xff3366cc.toInt(); val end = 0xffffcc00.toInt()
        (0 until 7).forEach { column ->
            assertEquals(ColorRelations.cornerMix(start, end, black, white, column, 0, 7), ColorRelations.between(start, end, column / 6f))
        }
    }
}
