package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CSP's Output size: a scale, pixels, or a resolution, from a 2480 × 3508 px A4 page at 300 dpi. */
class ExportSizingTest {
    private fun size(mode: ExportSizeMode, scale: Float = 100f, width: Int = 0, height: Int = 0, dpi: Float = 300f) =
        ExportSizing.pixels(mode, 2480f, 3508f, 300f, scale, width, height, dpi)

    @Test fun eachModeGivesItsStandardPixels() {
        assertEquals(1240 to 1754, size(ExportSizeMode.SCALE, scale = 50f))
        assertEquals(1000 to 1415, size(ExportSizeMode.PIXELS, width = 1000, height = 1415))
        assertEquals(1190 to 1684, size(ExportSizeMode.DPI, dpi = 144f))
        assertEquals(1415, ExportSizing.matching(1000, 2480f, 3508f))
    }

    @Test fun sizesPastTheLimitAreRefused() {
        assertNull(size(ExportSizeMode.SCALE, scale = 400f))
        assertNull(size(ExportSizeMode.PIXELS, width = 0, height = 10))
        assertNull(size(ExportSizeMode.DPI, dpi = 0f))
    }
}
