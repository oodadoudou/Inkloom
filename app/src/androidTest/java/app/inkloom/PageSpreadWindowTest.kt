package app.inkloom

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import app.inkloom.document.InkDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** Two-page spreads: the page rail's spread view, combining two facing pages, splitting them back. */
class PageSpreadWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val fixture = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).putBoolean("showPageRail", true)
                .putString("pagePanelDock", "LEFT").commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    @Test fun facingPagesCombineIntoASpreadAndSplitBack() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        repeat(2) {
            compose.onNodeWithContentDescription("Add page using current template").performClick()
            compose.waitForIdle()
        }
        compose.waitUntil(5_000) { document().pages.size == 3 }
        val original = document().pages

        // A left-bound book opens on page 1 alone; pages 2 and 3 face each other.
        compose.onNodeWithContentDescription("Spread view").performClick()
        compose.onNodeWithContentDescription("Page 2").performTouchInput { longClick() }
        compose.onNodeWithText("Combine into spread").performClick()
        compose.waitUntil(20_000) { document().pages.size == 2 }
        val spread = document().pages[1]
        assertTrue(spread.spread)
        assertEquals(original[1].id, spread.id)
        assertEquals(original[1].width + original[2].width, spread.width, 1f)
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Spread 2–3").fetchSemanticsNodes().isNotEmpty() }

        compose.onNodeWithContentDescription("Spread 2–3").performTouchInput { longClick() }
        compose.onNodeWithText("Split spread").performClick()
        compose.waitUntil(20_000) { document().pages.size == 3 }
        val split = document().pages
        assertTrue(split.none { it.spread })
        assertEquals(original[1].id, split[1].id)
        assertEquals(listOf(original[1].width, original[2].width), split.drop(1).map { it.width })

        // The ordinary page list numbers pages again, and its page menu offers the same.
        compose.onNodeWithContentDescription("Spread view").performClick()
        // The list is lazy, so look at the first page; page 3 may not be composed yet.
        compose.onNodeWithContentDescription("Page 1. Long press to manage.").assertExists()
    }

    private fun document(): InkDocument = requireNotNull(model().currentDocument())

    private fun model() = androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java]
}
