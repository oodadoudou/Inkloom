package app.inkloom.engine.v5.fill

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class ContourLinePaintTest {
    private val size = 60
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    /** A red ring of radius 24 around a blue ring of radius 8, both 2 px wide, on nothing. */
    private val rings = IntArray(size * size) { index ->
        val r = hypot(index % size - 30.0, index / size - 30.0)
        when {
            r in 23.0..25.0 -> red
            r in 7.0..9.0 -> blue
            else -> 0
        }
    }

    private fun red(colour: Int) = (colour shr 16) and 0xff
    private fun blue(colour: Int) = colour and 0xff

    @Test fun shadesFromTheOuterContourToTheInnerOneInTheirColours() {
        val result = requireNotNull(ContourLinePaint.paint(rings, size, size, 30, 14))
        fun at(x: Int, y: Int) = result.colors[y * size + x]
        val nearOuter = at(30, 8)   // radius 22
        val middle = at(30, 14)     // radius 16
        val nearInner = at(30, 20)  // radius 10
        assertTrue("next to the red line it is mostly red", red(nearOuter) > 200 && blue(nearOuter) < 60)
        assertTrue("halfway it is a blend", red(middle) in 80..180 && blue(middle) in 80..180)
        assertTrue("next to the blue line it is mostly blue", blue(nearInner) > 200 && red(nearInner) < 60)
        assertTrue("one level to the next is smooth", red(at(30, 12)) > red(at(30, 13)) && red(at(30, 13)) > red(at(30, 14)))
        assertEquals("inside the innermost line, its colour", blue, at(30, 30))
        assertEquals("outside the closed area nothing is painted", 0, at(2, 2))
    }

    @Test fun anAreaReachingTheEdgeOrATouchOnALineIsNotPainted() {
        assertNull(ContourLinePaint.paint(rings, size, size, 2, 2))
        assertNull(ContourLinePaint.paint(rings, size, size, 30, 6))
    }
}
