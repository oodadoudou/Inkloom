package app.inkloom.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

/** The Text launcher's Undo steps over a word typed with an input method in one go. */
class TextEditHistoryTest {
    @Test fun undoTakesBackAComposedWordInOneStep() {
        val history = TextEditHistory(TextFieldValue("A", TextRange(1)))
        listOf("n", "ni", "nih", "niha", "nihao").forEach { composing ->
            history.edit(TextFieldValue("A$composing", TextRange(1 + composing.length), composition = TextRange(1, 1 + composing.length)))
        }
        history.edit(TextFieldValue("A你好", TextRange(3)))
        history.undo()
        assertEquals("A", history.value.text)
        assertEquals(false, history.canUndo)
    }
}
