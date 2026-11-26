package app.inkloom

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import app.inkloom.document.ComicBinding
import app.inkloom.document.ComicPresets
import app.inkloom.document.InkDocument
import app.inkloom.document.InkPage
import app.inkloom.document.PageElement
import app.inkloom.document.StoryEdits
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.StoryEditorDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The story editor lists every page's text in reading order, edits it in place and adds lines under a page. */
class StoryEditorDialogTest {
    @get:Rule val compose = createComposeRule()

    private val first = InkPage(width = 1000f, height = 1000f, elements = listOf(
        PageElement.Text(id = "left", x = .1f, y = .1f, width = 200f, height = 100f, text = "Left line"),
        PageElement.Text(id = "right", x = .7f, y = .1f, width = 200f, height = 100f, text = "Right line"),
    ))
    private val book = InkDocument(title = "Book", pages = listOf(first, InkPage()))

    @Test fun editsAndNewLinesComeBackOnDone() {
        var applied: StoryEdits? = null
        compose.setContent { StoryEditorDialog(book, UiLanguage.ENGLISH, {}) { applied = it } }
        compose.onNodeWithText("Page 1").assertExists()
        compose.onNodeWithText("Page 2").assertExists()
        compose.onNodeWithText("Left line").performTextReplacement("Changed")
        compose.onNodeWithContentDescription("Add text to page 2").performClick()
        compose.onAllNodes(hasSetTextAction()).onLast().performTextInput("New dialogue")
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        val edits = requireNotNull(applied)
        assertEquals("Changed", edits.texts["left"])
        assertEquals(listOf("New dialogue"), edits.added[1])
    }

    @Test fun rightBoundBooksListTheRightLineFirst() {
        val manga = book.copy(comic = ComicPresets.all.first().setup.copy(binding = ComicBinding.RIGHT))
        compose.setContent { StoryEditorDialog(manga, UiLanguage.ENGLISH, {}) {} }
        val top = { text: String -> compose.onNodeWithText(text).fetchSemanticsNode().boundsInRoot.top }
        assertTrue("right-to-left reading puts the right line first", top("Right line") < top("Left line"))
    }

    @Test fun cancelDropsTheChanges() {
        var applied: StoryEdits? = null
        var dismissed = false
        compose.setContent { StoryEditorDialog(book, UiLanguage.ENGLISH, { dismissed = true }) { applied = it } }
        compose.onNodeWithText("Left line").performTextReplacement("Changed")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertNull(applied)
        assertEquals(true, dismissed)
    }
}
