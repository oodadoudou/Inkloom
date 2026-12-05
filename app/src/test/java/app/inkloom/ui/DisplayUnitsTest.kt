package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.UiGrayTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayUnitsTest {
    @After fun reset() { ActiveCanvasPreferences.value = CanvasPreferences(); DisplayUnits.dpi = 300f; DisplayUnits.brushPageWidth = 1600f }

    @Test fun lengthsShowInMillimetresAndTypedMillimetresComeBackAsPixels() {
        DisplayUnits.dpi = 254f
        ActiveCanvasPreferences.value = CanvasPreferences(lengthUnit = "mm")
        assertEquals("5.00 mm", DisplayUnits.length(50f))
        assertEquals(50f, DisplayUnits.typed("5", DisplayUnits.length(10f)).toFloat(), 1e-3f)
        ActiveCanvasPreferences.value = CanvasPreferences()
        assertEquals("50 px", DisplayUnits.wholeLength(50f))
        assertEquals("7", DisplayUnits.typed("7", "3 px"))
    }

    @Test fun pixelSettingsAndBrushSizesShowInMillimetresWithUnitOfLength() {
        DisplayUnits.dpi = 254f
        ActiveCanvasPreferences.value = CanvasPreferences(lengthUnit = "mm")
        assertEquals("mm", DisplayUnits.lengthUnit())
        assertEquals(.1f, DisplayUnits.lengthScale(), 1e-6f)
        assertEquals("1.20 mm", sizePresetLabel(12f))
        ActiveCanvasPreferences.value = CanvasPreferences()
        assertEquals(1f, DisplayUnits.lengthScale(), 0f)
        assertEquals("2.5 px", sizePresetLabel(2.5f))
    }

    @Test fun brushSizesInMillimetresFollowThePageTheBrushPaints() {
        // A4 at 600 dpi is 4961 px wide; size 10 paints 10 × 4961 / 1600 = 31 page pixels, 1.31 mm.
        DisplayUnits.dpi = 600f
        DisplayUnits.brushPageWidth = 4961f
        ActiveCanvasPreferences.value = CanvasPreferences(lengthUnit = "mm")
        assertEquals("1.31 mm", BrushLength(10f))
        assertEquals("1.31 mm", sizePresetLabel(10f))
        assertEquals(10f, DisplayUnits.typedBrush("1.3125", BrushLength(10f)).toFloat(), .01f)
        // Pixel-page sizes are page pixels.
        assertEquals("0.42 mm", sizePresetLabel(10f, pixel = true))
        ActiveCanvasPreferences.value = CanvasPreferences()
        assertEquals("10 px", BrushLength(10f))
        assertEquals("7", DisplayUnits.typedBrush("7", "10 px"))
    }

    @Test fun textSizesShowInPointsOrQ() {
        DisplayUnits.dpi = 72f
        assertEquals("12 pt", DisplayUnits.textSize(12f))
        ActiveCanvasPreferences.value = CanvasPreferences(textUnit = "Q")
        // 12 pt is 4.233 mm, 16.9 quarter millimetres.
        assertEquals("17 Q", DisplayUnits.textSize(12f))
        assertEquals(12f, DisplayUnits.typed("16.933", "17 Q").toFloat(), .01f)
    }

    @Test fun adjustDensityBrightensOrSharpensTheGreysButNotTheAccent() {
        val dark = UiGrayTheme.DARK
        fun level(argb: Int) = argb and 0xFF
        assertTrue(level(dark.argb(dark.surface, 1f)) > level(dark.argb(dark.surface)))
        assertTrue(level(dark.argb(dark.workspace, -1f)) < level(dark.argb(dark.workspace)))
        assertTrue(level(dark.argb(dark.text, -1f)) > level(dark.argb(dark.text)))
        assertEquals(dark.argb(dark.accent), dark.argb(dark.accent, 1f))
    }
}
