package app.inkloom.engine.v5.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RasterBlurTest {
    private val black = 0xff000000.toInt()
    private val white = 0xffffffff.toInt()

    @Test fun aHardEdgeBecomesAGradient() {
        val width = 20
        val pixels = IntArray(width * 3) { if (it % width < 10) black else white }
        val blurred = RasterBlur.blur(pixels, width, 3, 3)
        val row = (0 until width).map { blurred[width + it] and 255 }
        assertEquals("far left stays black", 0, row[0])
        assertEquals("far right stays white", 255, row[width - 1])
        assertTrue("the edge softens: $row", row[9] in 40..215 && row[10] in 40..215)
        assertTrue("monotonic: $row", row.zipWithNext().all { (a, b) -> a <= b })
    }

    @Test fun aFlatAreaIsUnchanged() {
        val colour = 0xff3a7bd5.toInt()
        val blurred = RasterBlur.blur(IntArray(64) { colour }, 8, 8, 4)
        assertTrue(blurred.all { it == colour })
        assertEquals("radius zero copies", 7, RasterBlur.blur(intArrayOf(7), 1, 1, 0).single())
    }

    @Test fun transparentNeighboursFadeTheEdgeWithoutDarkeningIt() {
        val red = 0xffff0000.toInt()
        val pixels = IntArray(10) { if (it < 5) red else 0 }
        val blurred = RasterBlur.blur(pixels, 10, 1, 2)
        val edge = blurred[5]
        assertTrue("alpha falls off", (edge ushr 24) in 1..254)
        assertTrue("colour stays red, not darker: ${Integer.toHexString(edge)}", (edge ushr 16 and 255) >= 250 && (edge and 0xffff) == 0)
    }

    @Test fun mixWeighsTowardTheBlurredPixel() {
        val grey = RasterBlur.mix(black, white, .5f, preserveAlpha = false)
        assertEquals(0xff, grey ushr 24)
        assertTrue((grey and 255) in 126..129)
        assertEquals(black, RasterBlur.mix(black, white, 0f, false))
        assertEquals(white, RasterBlur.mix(black, white, 1f, false))
        val faded = RasterBlur.mix(black, 0, 1f, preserveAlpha = false)
        assertEquals("blurring into transparency clears", 0, faded)
        val locked = RasterBlur.mix(0x80ff0000.toInt(), 0xff0000ff.toInt(), 1f, preserveAlpha = true)
        assertEquals("transparency lock keeps alpha", 0x80, locked ushr 24)
        assertEquals(0xff, locked and 255)
    }

    @Test fun radiusFollowsTheBrushWithinBounds() {
        assertEquals(1, RasterBlur.radiusFor(1f))
        assertEquals(10, RasterBlur.radiusFor(50f))
        assertEquals(24, RasterBlur.radiusFor(800f))
    }
}
