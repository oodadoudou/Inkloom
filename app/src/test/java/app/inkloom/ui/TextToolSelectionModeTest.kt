package app.inkloom.ui

import app.inkloom.settings.ObjectSelectionMode
import org.junit.Assert.assertEquals
import org.junit.Test

class TextToolSelectionModeTest {
    @Test fun theTextToolsOwnSelectionModeAddsTextsToTheSelection() {
        val selection = ElementSelection()
        selection.textToolMode = ObjectSelectionMode.ADD
        val primary = selection.texts(null, setOf("a"))
        val next = selection.texts(primary, setOf("b"))
        assertEquals(setOf("a", "b"), selection.all(next))
        selection.textToolMode = ObjectSelectionMode.REMOVE
        assertEquals(setOf("b"), selection.all(selection.texts(next, setOf("a"))))
    }
}
