package app.inkloom.document

import app.inkloom.settings.ViewSnapCodec
import app.inkloom.settings.ViewSnapSettings
import app.inkloom.ui.GradientMapSets
import app.inkloom.settings.UiLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewAndTimelapseExportTest {
    @Test fun timelapseExportsAtTheChosenLongSideAndAspect() {
        assertEquals(1920 to 1088, TimelapseExportOptions(longSide = 1920, aspect = TimelapseAspect.WIDE).size(800, 1200))
        assertEquals("a portrait canvas keeps its shape", 432 to 640, TimelapseExportOptions(longSide = 640).size(800, 1200))
        assertEquals(1280 to 1280, TimelapseExportOptions(longSide = 1280, aspect = TimelapseAspect.SQUARE).size(3000, 1000))
        val (w, h) = TimelapseExportOptions(longSide = 1920, aspect = TimelapseAspect.TALL).size(10, 10)
        assertTrue(w % 16 == 0 && h % 16 == 0 && h == 1920)
    }

    @Test fun theTransparentAreaSwitchIsKept() {
        val on = ViewSnapSettings(transparentArea = true)
        assertTrue(ViewSnapCodec.decode(ViewSnapCodec.encode(on)).transparentArea)
        assertFalse(ViewSnapCodec.decode("").transparentArea)
    }

    @Test fun theGradientMapListsTheDefaultSetThenTheUsersOwn() {
        assertEquals(1, GradientMapSets.sets(emptyList(), UiLanguage.ENGLISH).size)
        val mine = app.inkloom.settings.NamedGradientPreset("m", "Mine", GradientDefinition(stops = listOf(GradientColorStop(0f, 0xFF000000), GradientColorStop(1f, 0xFFFF0000))))
        val sets = GradientMapSets.sets(listOf(mine), UiLanguage.ENGLISH)
        assertEquals(listOf("Default", "My gradients"), sets.map { it.first })
        assertEquals(listOf("m"), sets[1].second.map { it.id })
    }
}
