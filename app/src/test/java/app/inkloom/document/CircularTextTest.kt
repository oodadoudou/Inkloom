package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** CSP's Circular text: letters on the circle, centred at the top clockwise, evenly round it when asked. */
class CircularTextTest {
    private fun place(text: String, circle: TextCircle, alignment: InkTextAlignment = InkTextAlignment.CENTER) =
        CircularTextLayout.place(text, circle, 1f, alignment) { 20f }

    @Test fun `letters sit on the circle and centre at the top, clockwise`() {
        val glyphs = place("ABC", TextCircle(radius = 100f))
        assertTrue(glyphs.all { hypot(it.x, it.y) in 99.9f..100.1f })
        val middle = glyphs[1]
        assertEquals(0f, middle.x, 1e-3f); assertEquals(-100f, middle.y, 1e-3f); assertEquals(0f, middle.degrees, 1e-3f)
        assertTrue("A left of the top, C right", glyphs[0].x < 0f && glyphs[2].x > 0f)
        assertEquals("letters 20 apart along a 100 radius", Math.toDegrees(.2).toFloat(), glyphs[2].degrees, 1e-3f)
    }

    @Test fun `left alignment starts at the top, counter-clockwise runs round the bottom`() {
        assertEquals(Math.toDegrees(.1).toFloat(), place("AB", TextCircle(), InkTextAlignment.START)[0].degrees, 1e-3f)
        val under = place("ABC", TextCircle(radius = 100f, clockwise = false))
        assertEquals(100f, under[1].y, 1e-3f)
        assertTrue("read left to right along the bottom", under[0].x < under[2].x)
    }

    @Test fun `even spacing spreads the letters round the whole circle`() {
        val glyphs = place("ABCD", TextCircle(even = true))
        assertEquals(listOf(0f, 90f, 180f, 270f), glyphs.map { (it.degrees + 360f) % 360f }.map { Math.round(it).toFloat() })
    }
}
