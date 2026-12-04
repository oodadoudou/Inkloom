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

    @Test fun closeGapPaintsARingWithABreakThatOtherwiseLeaks() {
        // The red ring opened by a 2 px break at the top.
        val broken = rings.copyOf().also { for (y in 0..10) for (x in 29..30) it[y * size + x] = 0 }
        assertNull(ContourLinePaint.paint(broken, size, size, 30, 14, ContourPaintOptions(closeGapPixels = 0)))
        val closed = requireNotNull(ContourLinePaint.paint(broken, size, size, 30, 14, ContourPaintOptions(closeGapPixels = 3)))
        assertTrue("the area is shaded red to blue", blue(closed.colors[20 * size + 30]) > 200)
        assertEquals("outside the ring stays unpainted", 0, closed.colors[2 * size + 2])
    }

    @Test fun transparentAsContourPaintsOutsideFadingToNothingAtTheEdge() {
        val result = requireNotNull(ContourLinePaint.paint(rings, size, size, 2, 30, ContourPaintOptions(transparentAsContour = true)))
        val nearRing = result.colors[30 * size + 3]
        val atEdge = result.colors[30 * size]
        assertTrue("next to the red ring it is red and nearly opaque", red(nearRing) > 200 && (nearRing ushr 24) > 120)
        assertTrue("at the edge it has faded out", (atEdge ushr 24) < 60)
    }

    @Test fun blackLinesArePassedOverUnlessTheyAreContours() {
        // A black stroke across the area between the rings.
        val black = 0xFF000000.toInt()
        val inked = rings.copyOf().also { for (y in 10..20) it[y * size + 30] = black }
        val passed = requireNotNull(ContourLinePaint.paint(inked, size, size, 34, 14))
        assertTrue("the black stroke is painted over like the area", passed.colors[14 * size + 30] != 0)
        val contour = requireNotNull(ContourLinePaint.paint(inked, size, size, 34, 14, ContourPaintOptions(blackAsContour = true)))
        assertEquals("as a contour the stroke itself is not painted", 0, contour.colors[14 * size + 30])
    }

    @Test fun areaScalingPaintsUnderTheLines() {
        val plain = requireNotNull(ContourLinePaint.paint(rings, size, size, 30, 14))
        val grown = requireNotNull(ContourLinePaint.paint(rings, size, size, 30, 14, ContourPaintOptions(areaScalingPixels = 2)))
        assertEquals("the red line itself is not painted", 0, plain.colors[6 * size + 30])
        assertTrue("grown, the paint reaches under the red line", grown.colors[6 * size + 30] != 0)
    }
}
