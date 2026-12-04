package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.LayerGenerator
import app.inkloom.document.PageElement
import app.inkloom.settings.ObjectKinds
import app.inkloom.settings.ObjectToolSettings
import app.inkloom.settings.SelectableObject
import app.inkloom.settings.TextToolSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectToolSettingsTest {
    @Test
    fun selectLayerSkipsFillLayersByDefaultAndTextOnlyWhenAsked() {
        val fill = InkLayer(id = "fill", name = "Fill", generator = LayerGenerator.Fill())
        val textLayer = InkLayer(id = "text", name = "Text")
        val words = PageElement.Text(x = 0f, y = 0f, text = "A", layerId = "text")
        val defaults = ObjectToolSettings()
        assertFalse(ObjectKinds.selectLayerTakes(defaults, fill, ObjectKinds.of(fill, emptyList()), locked = false))
        val textKind = ObjectKinds.of(textLayer, listOf(words))
        assertEquals(SelectableObject.TEXT, textKind)
        assertTrue(ObjectKinds.selectLayerTakes(defaults, textLayer, textKind, locked = false))
        assertFalse(ObjectKinds.selectLayerTakes(defaults.copy(skipText = true), textLayer, textKind, locked = false))
    }

    @Test
    fun changingOneSettingOfTheSelectedTextLeavesItsOtherValuesAlone() {
        val text = PageElement.Text(x = 10f, y = 20f, text = "Hello", colorArgb = 0xFFCC2222, textSize = 30f, lineSpacing = 1.5f,
            letterSpacing = .1f, edgeWidth = 2f, edgeArgb = 0xFF00FF00, rotationDegrees = 12f, wrap = true)
        val shown = SelectedTextSettings.of(text, TextToolSettings())
        val changed = shown.copy(size = 60f).changes(shown, text)
        assertEquals(text.copy(textSize = 60f), changed)
    }
}
