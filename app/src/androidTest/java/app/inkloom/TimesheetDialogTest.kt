package app.inkloom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextReplacement
import app.inkloom.document.AnimationCel
import app.inkloom.document.AnimationFolder
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerRole
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.TimesheetDialog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Gap 23: the timesheet edits cel timing per frame, and its edits are the timeline's. */
class TimesheetDialogTest {
    @get:Rule val compose = createComposeRule()

    private fun folder(id: String, vararg cels: Pair<String, Int>) = listOf(
        InkLayer(id = id, name = id, role = LayerRole.FOLDER, animation = AnimationFolder(cels = cels.map { AnimationCel(it.first, it.second) }, current = cels.first().first))) +
        (1..3).map { InkLayer(id = "$id$it", name = "Cel $it", parentId = id) }

    private var page by mutableStateOf(InkPage(layers = folder("Walk", "Walk1" to 2, "Walk2" to 1) + folder("FX", "FX1" to 3)))
    private val edits = mutableListOf<InkPage>()
    private fun cels(id: String) = page.layers.first { it.id == id }.animation!!.cels.map { it.layerId to it.frames }

    private fun show() = compose.setContent {
        TimesheetDialog(page, UiLanguage.ENGLISH, onEdit = { change -> change(page)?.let { edits += page; page = it } }, onDismiss = {}, initialFolderId = "Walk")
    }

    @Test fun cellsShowKeysAndHoldsForEveryFolder() {
        show()
        compose.onNodeWithText("Timesheet").assertIsDisplayed()
        compose.onNodeWithContentDescription("Walk 1 Cel 1").assertIsDisplayed()
        compose.onNodeWithContentDescription("Walk 2 Cel 1").assertIsDisplayed()
        compose.onNodeWithContentDescription("Walk 3 Cel 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("FX 3 Cel 1").assertIsDisplayed()
        compose.onNodeWithContentDescription("Walk 4").assertIsDisplayed()
    }

    @Test fun pickingTypingHoldingInsertingAndDeletingRewriteTheCels() {
        show()
        // A drawing picked inside a hold starts a new cel there.
        compose.onNodeWithContentDescription("Walk 2 Cel 1").performClick()
        compose.onNodeWithText("3  Cel 3").performClick()
        compose.waitUntil(5_000) { cels("Walk") == listOf("Walk1" to 1, "Walk3" to 1, "Walk2" to 1) }
        // The selection moved down a frame: a typed number goes there.
        compose.onNodeWithContentDescription("Cel number").performTextReplacement("1")
        compose.onNodeWithContentDescription("Cel number").performImeAction()
        compose.waitUntil(5_000) { cels("Walk") == listOf("Walk1" to 1, "Walk3" to 1, "Walk1" to 1) }
        // The key on frame 2 becomes a hold of frame 1.
        compose.onNodeWithContentDescription("Walk 2 Cel 3").performClick()
        compose.onNodeWithContentDescription("Hold").performClick()
        compose.waitUntil(5_000) { cels("Walk") == listOf("Walk1" to 2, "Walk1" to 1) }
        compose.onNodeWithContentDescription("Insert frame").performClick()
        compose.waitUntil(5_000) { cels("Walk") == listOf("Walk1" to 3, "Walk1" to 1) }
        compose.onNodeWithContentDescription("Delete frame").performClick()
        compose.onNodeWithContentDescription("Delete frame").performClick()
        compose.waitUntil(5_000) { cels("Walk") == listOf("Walk1" to 1, "Walk1" to 1) }
        assertEquals(listOf("FX1" to 3), cels("FX"))
        assertEquals(6, edits.size)
    }

    @Test fun aFrameNumberShowsThatFrameOnEveryFolder() {
        show()
        compose.onNodeWithContentDescription("Frame 3").performClick()
        compose.waitUntil(5_000) { page.layers.first { it.id == "Walk" }.animation!!.current == "Walk2" }
        assertTrue(page.layers.first { it.id == "Walk2" }.visible)
        assertFalse(page.layers.first { it.id == "Walk1" }.visible)
    }

    @Test fun aPageWithoutAnimationSaysSo() {
        page = InkPage()
        show()
        compose.onNodeWithText("No animation folders on this page").assertIsDisplayed()
    }
}
