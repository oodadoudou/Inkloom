package app.inkloom.document

import app.inkloom.settings.AppSettings
import app.inkloom.settings.AppSettingsBackupCodec
import app.inkloom.settings.BrushSizeList
import app.inkloom.settings.BrushSizePresets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSizeLimitsTest {
    @Test fun `brushes reach 5000 px and keep 0_5 px`() {
        assertEquals(5000f, BrushSizeLimits.clamp(5000f))
        assertEquals(5000f, BrushSizeLimits.clamp(80_000f))
        assertEquals(.5f, BrushSizeLimits.clamp(.1f))
        assertEquals("not a number", 24f, BrushSizeLimits.clamp(Float.NaN, 24f))
    }

    @Test fun `the size bar runs both ends and every size in between round trips`() {
        assertEquals(0f, BrushSizeLimits.fraction(.5f), 1e-6f)
        assertEquals(1f, BrushSizeLimits.fraction(5000f), 1e-6f)
        assertEquals(5000f, BrushSizeLimits.size(1f), .01f)
        listOf(.7f, 1f, 3f, 12f, 40f, 400f, 1200f, 5000f).forEach { size ->
            assertEquals("$size", size, BrushSizeLimits.size(BrushSizeLimits.fraction(size)), size * 1e-4f)
        }
        val positions = BrushSizeList.STANDARD.map(BrushSizeLimits::fraction)
        assertEquals("larger sizes sit further along", positions.sorted(), positions)
    }

    @Test fun `small sizes keep room on the bar`() {
        // Each doubling takes the same length, so the first 10 px still take about a third of the bar.
        assertTrue(BrushSizeLimits.fraction(10f) > .3f)
        assertEquals(BrushSizeLimits.fraction(20f) - BrushSizeLimits.fraction(10f),
            BrushSizeLimits.fraction(2000f) - BrushSizeLimits.fraction(1000f), 1e-5f)
    }

    @Test fun `the size dots run from 0_7 to 5000 px`() {
        val sizes = BrushSizeList.STANDARD
        assertEquals(.7f, sizes.first()); assertEquals(5000f, sizes.last())
        assertEquals(50, sizes.size)
        assertTrue("within what the palette keeps", sizes.size <= BrushSizeList.MAX)
        assertEquals("shown as listed", sizes, BrushSizeList.shown(sizes, pixel = false))
        assertTrue(sizes.all { it in BrushSizeLimits.RANGE })
    }

    @Test fun `sizes saved before the limit grew read unchanged and large ones are kept`() {
        listOf(.5f, 5f, 24f, 400f).forEach { assertEquals(it, BrushSizePresets.rounded(it, pixel = false)) }
        assertEquals(3000f, BrushSizePresets.rounded(3000f, pixel = false))
        val saved = AppSettingsBackupCodec.encode(AppSettings(penSize = 400f, eraserSize = 2500f), emptyList())
        val restored = AppSettingsBackupCodec.decode(saved).getOrThrow().settings
        assertEquals(400f, restored.penSize); assertEquals(2500f, restored.eraserSize)
    }

    @Test fun `the paint ops take a 5000 px brush on a wide page`() {
        // 5000 on a 1600-wide reference becomes about 7750 pixels on a 2480-pixel page, twice that zoomed out.
        val diameter = BrushSizeLimits.DOCUMENT_MAX / 1600f * 2480f
        assertTrue(diameter <= BrushSizeLimits.MAX_DAB_PIXELS)
        app.inkloom.engine.v5.raster.WetPaintDefinition(diameter, 0xff000000.toInt())
        app.inkloom.engine.v5.raster.DryInkDefinition(diameter, 0xff000000.toInt())
    }
}
