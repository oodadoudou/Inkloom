package app.inkloom

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/** The Rails workspace: every bar can be cleared and brought back from Views, and the panel rail moves sides. */
class RailsWorkspaceWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val fixture = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    private fun openNotebook() {
        compose.onNodeWithContentDescription("Notebook Distributed Systems. Long press to move.").performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Move panel rail").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun views(action: () -> Unit) {
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        action()
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
    }

    @Test fun hideAllClearsEveryBarAndViewsBringsEachBack() {
        openNotebook()
        compose.onNodeWithContentDescription("Eraser").assertExists()
        // The drawing tools have no context bar, as in CSP; the paint bucket keeps one.
        compose.onNodeWithContentDescription("Move tool options").assertDoesNotExist()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("Move tool options").assertExists()
        views { compose.onNodeWithContentDescription("Hide all views").performClick() }
        compose.onNodeWithContentDescription("Move panel rail").assertDoesNotExist()
        compose.onNodeWithContentDescription("Move tool options").assertDoesNotExist()
        compose.onNodeWithContentDescription("Eraser").assertDoesNotExist()
        // The top bar stays, so Views is always reachable.
        compose.onNodeWithContentDescription("Gallery").assertExists()

        views { compose.onNodeWithContentDescription("Show Panel rail view").performClick() }
        compose.onNodeWithContentDescription("Move panel rail").assertExists()
        compose.onNodeWithContentDescription("Eraser").assertDoesNotExist()
        views {
            compose.onNodeWithContentDescription("Show Tools view").performClick()
            compose.onNodeWithContentDescription("Show Tool options view").performClick()
        }
        compose.onNodeWithContentDescription("Eraser").assertExists()
        compose.onNodeWithContentDescription("Move tool options").assertExists()
    }

    @Test fun thePanelRailDragsToTheOtherSideAndStaysThere() {
        openNotebook()
        val width = compose.onRoot().fetchSemanticsNode().size.width
        fun railX() = compose.onNodeWithContentDescription("Move panel rail").fetchSemanticsNode().boundsInRoot.center.x
        assertTrue("The rail starts on the right", railX() > width / 2f)
        compose.onNodeWithContentDescription("Move panel rail").performTouchInput {
            swipe(center, Offset(center.x - width * .8f, center.y), durationMillis = 700)
        }
        compose.waitForIdle()
        assertTrue("Released past the middle, the rail docks on the left", railX() < width / 2f)
        // A short drag back does not cross the middle: the rail stays left.
        compose.onNodeWithContentDescription("Move panel rail").performTouchInput {
            swipe(center, Offset(center.x + width * .2f, center.y), durationMillis = 500)
        }
        compose.waitForIdle()
        assertTrue(railX() < width / 2f)
        assertTrue("The side is kept", app.inkloom.settings.AppSettingsStore(compose.activity).load().panelRailLeft)
    }
}
