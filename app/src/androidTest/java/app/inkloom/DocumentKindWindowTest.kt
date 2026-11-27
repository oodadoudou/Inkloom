package app.inkloom

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.inkloom.document.DocumentKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** Creating canvas and pixel files from the library, and switching a notebook's type. */
class DocumentKindWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val fixture = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2).commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    private fun model() = androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java]
    private fun documents() = model().state.value.documents

    @Test fun creatingCanvasAndPixelFilesUsesTheirSizes() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Canvas").performClick()
        // CSP's New dialog: the size list names each preset with its pixels, and the dpi is in view.
        compose.onNodeWithText("Resolution (dpi)").performTextReplacement("350")
        compose.onNodeWithContentDescription("Size").performClick()
        compose.onNodeWithText("Square · 2048 × 2048 px").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(10_000) { documents().any { it.kind == DocumentKind.CANVAS } }
        val canvas = documents().single { it.kind == DocumentKind.CANVAS }
        assertEquals("Untitled Canvas", canvas.title)
        assertEquals(2048f, canvas.pages.single().width)
        assertEquals(350f, canvas.pages.single().dpi)
        // A picture opens without notebook controls but keeps its zoom.
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Quick zoom").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Toggle pages").assertDoesNotExist()
        compose.onNodeWithContentDescription("Previous page").assertDoesNotExist()

        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Gallery").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Gallery").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("New Note").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Pixel").performClick()
        compose.onNodeWithContentDescription("Size").performClick()
        compose.onNodeWithText("Custom").performClick()
        compose.onNodeWithText("Width (px)").performTextReplacement("48")
        compose.onNodeWithText("Height (px)").performTextReplacement("24")
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(10_000) { documents().any { it.kind == DocumentKind.PIXEL } }
        val pixel = documents().single { it.kind == DocumentKind.PIXEL }
        assertEquals("Untitled Pixel Art", pixel.title)
        assertEquals(48f to 24f, pixel.pages.single().let { it.width to it.height })
    }

    @Test fun aNotebookKeepsItsPageControls() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Quick zoom").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Toggle pages").assertExists()
        compose.onNodeWithContentDescription("Previous page").assertExists()
    }

    @Test fun switchingANotebookToACanvasCanSplitItsPages() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText("New Note").fetchSemanticsNodes().isNotEmpty() }
        var id = ""
        compose.activity.runOnUiThread {
            id = model().createNote("Studies").id
            model().addPage(id); model().addPage(id)
        }
        compose.waitUntil(10_000) { documents().singleOrNull { it.id == id }?.pages?.size == 3 }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Studies").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithContentDescription("Document actions").onFirst().performClick()
        compose.onNodeWithText("Type…").performClick()
        compose.onNodeWithText("Canvas").performClick()
        compose.onNodeWithText("Split").performClick()
        compose.waitUntil(10_000) { documents().count { it.kind == DocumentKind.CANVAS } == 3 }
        val canvases = documents().filter { it.kind == DocumentKind.CANVAS }
        assertEquals(1, canvases.single { it.id == id }.pages.size)
        assertTrue(canvases.map { it.title }.containsAll(listOf("Studies", "Studies 2", "Studies 3")))
    }
}
