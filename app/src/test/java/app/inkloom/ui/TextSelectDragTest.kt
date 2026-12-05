package app.inkloom.ui

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.PageElement
import app.inkloom.settings.TextDragOperation
import app.inkloom.settings.TextToolMore
import app.inkloom.settings.TextToolSettings
import org.junit.Assert.assertEquals
import org.junit.Test

class TextSelectDragTest {
    private val settings = TextToolSettings(more = TextToolMore(dragOperation = TextDragOperation.SELECT_TEXT))
    private val text = PageElement.Text(x = .2f, y = .2f, width = 100f, height = 50f, text = "Hi", layerId = "words")

    @Test fun selectTextPassesOverHiddenAndLockedTexts() {
        val shown = InkPage(width = 1000f, height = 1000f, layers = listOf(InkLayer(id = "words", name = "Words")), elements = listOf(text))
        assertEquals(TextToolGesture.Select(text.id), textToolGesture(settings, shown, .1f, .1f, .5f, .5f))
        listOf(InkLayer(id = "words", name = "Words", visible = false), InkLayer(id = "words", name = "Words", locked = true)).forEach { layer ->
            assertEquals(TextToolGesture.Ignore, textToolGesture(settings, shown.copy(layers = listOf(layer)), .1f, .1f, .5f, .5f))
        }
        // Inside a hidden folder.
        val folder = InkLayer(id = "f", name = "F", role = app.inkloom.document.LayerRole.FOLDER, visible = false)
        assertEquals(TextToolGesture.Ignore, textToolGesture(settings, shown.copy(layers = listOf(folder, InkLayer(id = "words", name = "Words", parentId = "f"))), .1f, .1f, .5f, .5f))
    }
}
