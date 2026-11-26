package app.inkloom.engine.v5.composite

import app.inkloom.brushpresetv5.WatercolorEdgeSettings
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.WatercolorEdge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatercolorEdgeFilterTest {
    private fun square(size: Int, from: Int, until: Int) = IntArray(size * size) { index ->
        val x = index % size
        val y = index / size
        if (x in from until until && y in from until until) 255 else 0
    }

    @Test fun maskIsAlphaMinusBlurredAlphaNormalisedToTheBoundary() {
        val filter = WatercolorEdgeFilter(WatercolorEdge(rangePixels = 3f))
        val mask = IntArray(400)
        filter.edgeMask(square(20, 5, 15), mask, 20, 20)

        // Boundary column: 4 of 7 window columns covered, blurred = 145, mask = 2 * (255 - 145).
        assertEquals(220, mask[10 * 20 + 5])
        // Two pixels in: 6 of 7 covered, blurred = 218.
        assertEquals(74, mask[10 * 20 + 7])
        // At the range the window is fully inside the stroke.
        assertEquals(0, mask[10 * 20 + 8])
        assertEquals(0, mask[10 * 20 + 10])
        assertEquals("No edge outside the stroke", 0, mask[10 * 20 + 4])
    }

    @Test fun blurSpreadsTheMaskButNeverOutsideTheStroke() {
        val sharp = IntArray(400)
        val soft = IntArray(400)
        WatercolorEdgeFilter(WatercolorEdge(rangePixels = 3f)).edgeMask(square(20, 5, 15), sharp, 20, 20)
        WatercolorEdgeFilter(WatercolorEdge(rangePixels = 3f, blurPixels = 2f)).edgeMask(square(20, 5, 15), soft, 20, 20)

        assertTrue(soft[10 * 20 + 8] > 0)
        assertTrue(soft[10 * 20 + 5] < sharp[10 * 20 + 5])
        assertEquals(0, soft[10 * 20 + 4])
    }

    @Test fun shadingRaisesOpacityAndDarkensByStrength() {
        val filter = WatercolorEdgeFilter(WatercolorEdge(rangePixels = 3f, opacity = .5f, darkness = .5f))
        assertEquals("C0603018", "%08X".format(filter.shade(0x80804020.toInt(), 255)))
        assertEquals(0x80804020.toInt(), filter.shade(0x80804020.toInt(), 0))
        assertEquals(0, filter.shade(0, 255))
    }

    @Test fun vividDeepensColourInsteadOfMixingTowardBlack() {
        val normal = WatercolorEdgeFilter(WatercolorEdge(rangePixels = 3f, opacity = 0f, darkness = 1f))
        val vivid = WatercolorEdgeFilter(WatercolorEdge(rangePixels = 3f, opacity = 0f, darkness = 1f, vivid = true))
        val pixel = 0xFFFF8000.toInt()
        assertEquals("Normal mixes fully to black", 0xFF000000.toInt(), normal.shade(pixel, 255))
        assertEquals("Vivid keeps a saturated channel", 0xFF, vivid.shade(pixel, 255) ushr 16 and 0xff)
    }

    @Test fun renderDarkensTheBorderAcrossTilesAndLeavesTheCentre() {
        val delta = PixelTileSurface(128, 128, 64)
        delta.beginWrite("stroke").run {
            for (y in 20 until 100) for (x in 20 until 100) setPixel(x, y, 0xFF808080.toInt())
            commit().close()
        }
        val filter = WatercolorEdgeFilter(WatercolorEdge(rangePixels = 4f, opacity = 0f, darkness = 1f))
        val region = PixelRect(0, 0, 64, 64)
        val output = IntArray(64 * 64)
        filter.render(delta.snapshot(), region, output)

        assertTrue((output[40 * 64 + 20] and 0xff) < 0x80)
        assertEquals(0xFF808080.toInt(), output[40 * 64 + 40])
        assertEquals("The tile edge at x=63 reads its neighbour, so it is interior", 0xFF808080.toInt(), output[63 * 64 + 63])
        assertEquals(0, output[10 * 64 + 10])
    }

    @Test fun presetDistancesScaleToTheLayerAndInertEdgesDropOut() {
        val edge = WatercolorEdge.of(WatercolorEdgeSettings(range = 10f, opacity = .3f, darkness = .2f, blur = 2f), 2f)
        assertEquals(20f, edge!!.rangePixels, 0f)
        assertEquals(4f, edge.blurPixels, 0f)
        assertNull(WatercolorEdge.of(WatercolorEdgeSettings(range = 5f, opacity = 0f, darkness = 0f), 1f))
        assertNull(WatercolorEdge.of(null, 1f))
    }
}
