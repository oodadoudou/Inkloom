package app.inkloom.ui

import app.inkloom.settings.PanelRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubViewGeometryTest {
    // A 100 x 50 picture in a 200 x 200 view: fitted it is 200 x 100, centred, so its top-left pixel shows at (0, 50).
    private fun point(x: Float, y: Float, zoom: Float = 1f, panX: Float = 0f, panY: Float = 0f, rotation: Float = 0f, flipped: Boolean = false, flippedVertically: Boolean = false) =
        SubViewGeometry.imagePoint(x, y, 200f, 200f, 100, 50, zoom, panX, panY, rotation, flipped, flippedVertically)

    @Test fun `the eyedropper reads the pixel under the pen`() {
        assertEquals(0 to 0, point(1f, 51f))
        assertEquals(99 to 49, point(199f, 149f))
        assertEquals(50 to 25, point(100f, 100f))
        assertNull("above the picture", point(100f, 40f))
        assertEquals("zoomed in twice, the centre stays and the corner moves out", 25 to 12, point(1f, 51f, zoom = 2f))
        assertEquals("panned right by 20, the pixel under the pen is 10 to the left", 40 to 25, point(100f, 100f, panX = 20f))
    }

    @Test fun `flips mirror the picture each way`() {
        assertEquals(99 to 0, point(1f, 51f, flipped = true))
        assertEquals(0 to 49, point(1f, 51f, flippedVertically = true))
        assertEquals(99 to 49, point(1f, 51f, flipped = true, flippedVertically = true))
    }

    @Test fun `a turned picture is read where it shows`() {
        // Turned a quarter clockwise, the picture's top-left corner shows at the top right of its upright box.
        assertEquals(0 to 0, point(149f, 1f, rotation = 90f))
        assertEquals(0 to 49, point(51f, 1f, rotation = 90f))
        assertNull("where the unturned picture was, there is now nothing", point(1f, 100f, rotation = 90f))
    }

    @Test fun `rotation goes in five degree steps and wraps`() {
        assertEquals(5f, SubViewGeometry.turned(0f, 1), .001f)
        assertEquals(-5f, SubViewGeometry.turned(0f, -1), .001f)
        assertEquals(-180f, SubViewGeometry.turned(175f, 1), .001f)
        assertEquals(175f, SubViewGeometry.turned(-180f, -1), .001f)
    }
}

class PenPopupPlacementTest {
    private fun place(x: Float?, y: Float?) = PenPopupPlacement.rect(x, y, 300f, 420f, 1200f, 800f)

    @Test fun `the palette opens beside the pen, on the side with room`() {
        assertEquals(PanelRect(212f, 112f, 300f, 420f), place(200f, 100f))
        assertEquals("near the right edge it opens to the left of the pen", 1100f - 12f - 300f, place(1100f, 100f).x, .001f)
        assertEquals("near the bottom it opens above the pen", 700f - 12f - 420f, place(200f, 700f).y, .001f)
    }

    @Test fun `it always stays inside the workspace`() {
        listOf(0f to 0f, 1199f to 799f, 600f to 400f, -50f to 2000f).forEach { (x, y) ->
            val rect = place(x, y)
            assertEquals(true, rect.x >= 0f && rect.y >= 0f && rect.right <= 1200f && rect.bottom <= 800f)
        }
        val small = PenPopupPlacement.rect(100f, 100f, 300f, 420f, 240f, 300f)
        assertEquals("a small window gets a palette that fits it", true, small.right <= 240f && small.bottom <= 300f && small.x >= 0f && small.y >= 0f)
        assertEquals("a pen never seen: the middle", PanelRect(450f, 190f, 300f, 420f), place(null, null))
    }
}
