package app.inkloom.ui

import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.UiGrayTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayUnitsTest {
    @After fun reset() { ActiveCanvasPreferences.value = CanvasPreferences(); DisplayUnits.dpi = 300f }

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
