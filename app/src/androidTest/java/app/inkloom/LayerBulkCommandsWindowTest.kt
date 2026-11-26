package app.inkloom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.defaultInkLayers
import app.inkloom.settings.CommandCatalog
import app.inkloom.ui.LayerBulkAction
import app.inkloom.ui.LayerBulkDeleteDialog
import app.inkloom.ui.LayerBulkDeletion
import app.inkloom.ui.layerBulkDeletion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** Delete empty / hidden layers ask first, naming how many layers go; the commands are bindable. */
class LayerBulkCommandsWindowTest {
    @get:Rule val compose = createComposeRule()

    private val page = InkPage(layers = defaultInkLayers() + listOf(
        InkLayer(id = "a", name = "A", visible = false), InkLayer(id = "b", name = "B", visible = false), InkLayer(id = "c", name = "C")))

    @Test fun deleteHiddenConfirmsWithTheCount() {
        var confirmed = 0
        var shown by mutableStateOf<LayerBulkDeletion?>(layerBulkDeletion(LayerBulkAction.DELETE_HIDDEN, page) { null })
        assertEquals(setOf("a", "b"), shown!!.layerIds)
        compose.setContent { shown?.let { LayerBulkDeleteDialog(it, onConfirm = { confirmed++; shown = null }, onDismiss = { shown = null }) } }
        compose.onNodeWithText("Delete hidden layers").assertIsDisplayed()
        compose.onNodeWithText("2 layers").assertIsDisplayed()
        compose.onNodeWithText("Delete").performClick()
        compose.waitForIdle()
        assertEquals(1, confirmed)
        assertNull(shown)
    }

    @Test fun nothingToDeleteOnlyCloses() {
        var shown by mutableStateOf<LayerBulkDeletion?>(LayerBulkDeletion(LayerBulkAction.DELETE_EMPTY, emptySet()))
        compose.setContent { shown?.let { LayerBulkDeleteDialog(it, onConfirm = { error("nothing to delete") }, onDismiss = { shown = null }) } }
        compose.onNodeWithText("No empty layers").assertIsDisplayed()
        compose.onNodeWithText("Cancel").assertDoesNotExist()
        compose.onNodeWithText("OK").performClick()
        compose.waitForIdle()
        assertNull(shown)
    }

    @Test fun theCommandsAreInTheShortcutCatalog() {
        listOf(CommandCatalog.DELETE_EMPTY_LAYERS, CommandCatalog.DELETE_HIDDEN_LAYERS, CommandCatalog.HIDE_DRAFT_LAYERS)
            .forEach { assertNotNull(it, CommandCatalog.find(it)) }
        assertNull("hiding drafts needs no confirmation", layerBulkDeletion(LayerBulkAction.HIDE_DRAFTS, page) { null })
    }
}
