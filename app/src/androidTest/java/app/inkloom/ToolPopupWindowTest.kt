package app.inkloom

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import app.inkloom.document.FillSubTool
import app.inkloom.document.RulerToolMode
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettingsStore
import app.inkloom.ui.ContextBarToolTag
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.ToolPopupTag
import app.inkloom.ui.ToolSettingsMoreTag
import app.inkloom.ui.ToolSubtoolTagPrefix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/**
 * Every tool's pop-up, as the pop-up Tool Group and Tool Settings: re-tap the tool on the rail or
 * tap the context bar's chip. Each test counts its actions.
 */
class ToolPopupWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val clean = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2).commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(clean).around(compose)

    private val store get() = AppSettingsStore(compose.activity)
    private fun popupOpen() = compose.onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isNotEmpty()

    private fun openNote() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(5_000) { runCatching { canvas() }.isSuccess }
    }

    @Test fun reTappingFillOnTheRailOpensItsSubToolsAndSettingsAndChangesSubToolInTwoActions() {
        openNote()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.FILL }
        assertTrue("no pop-up on the first tap", !popupOpen())
        compose.onNodeWithContentDescription("Paint bucket").performClick()                         // 1
        compose.waitUntil(5_000) { popupOpen() }
        FillSubTool.entries.forEach { compose.onNodeWithTag(ToolSubtoolTagPrefix + it.name).assertExists() }
        compose.onNodeWithTag(ToolSubtoolTagPrefix + FillSubTool.ENCLOSE_AND_FILL.name).performClick() // 2
        compose.waitUntil(5_000) { store.load().fillSubTool == FillSubTool.ENCLOSE_AND_FILL }
        compose.onNodeWithTag(ToolSubtoolTagPrefix + FillSubTool.ENCLOSE_AND_FILL.name).assertIsSelected()
        compose.onNodeWithTag(ContextBarToolTag).assertTextContains("Enclose and fill")
        compose.closeToolPopup()
        assertTrue(!popupOpen())
    }

    @Test fun closeGapIsOneDragInTheContextBarAndTheOldDropdownIsGone() {
        openNote()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.onAllNodesWithContentDescription("Advanced fill settings").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        listOf("Leak prevention", "Transparency tolerance", "Area scaling").forEach { compose.onNodeWithContentDescription(it).assertExists() }
        compose.onNodeWithContentDescription("Leak prevention").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(12f) } // 1
        compose.waitUntil(5_000) { store.load().fillCloseGapPixels == 12f }
    }

    @Test fun anEyeInMorePinsASettingToThePopupAndTheContextBar() {
        openNote()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.openToolPopup()
        compose.onNodeWithTag(ToolSettingsMoreTag).performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Anti-aliasing in tool settings").performScrollTo().performClick()
        compose.waitUntil(5_000) { "fill.antiAlias" in store.load().toolPropertyPins.stored(EditorTool.FILL) }
        compose.onNodeWithContentDescription("Hide Anti-aliasing from tool settings").assertExists()
    }

    @Test fun rulerTypeIsTwoActionsAndTheRulerShowsItsSettings() {
        openNote()
        compose.onNodeWithContentDescription("Ruler").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.RULER }
        compose.onNodeWithTag(ContextBarToolTag).assertTextContains("Linear ruler")
        compose.onNodeWithContentDescription("Ruler").performClick()                                // 1
        compose.waitUntil(5_000) { popupOpen() }
        compose.onAllNodesWithText("Snap to rulers").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty()) }
        compose.onNodeWithTag(ToolSubtoolTagPrefix + RulerToolMode.CURVE.name).performClick()        // 2
        compose.waitUntil(5_000) { store.load().rulerToolMode == RulerToolMode.CURVE }
    }

    @Test fun textToolSettingsShowInItsDialogAndReachTheStore() {
        openNote()
        compose.onNodeWithContentDescription("Text").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Insert text").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Font").assertExists()
        compose.onNodeWithContentDescription("Bold").performClick()
        compose.waitUntil(5_000) { store.load().textTool.bold }
        compose.onNodeWithContentDescription("Direction").performScrollTo().performClick()
        compose.onNodeWithText("Vertical").performClick()
        compose.waitUntil(5_000) { store.load().textTool.vertical }
    }

    @Test fun selectionModeSitsInTheContextBarAndThePopupListsTheSubTools() {
        openNote()
        compose.onNodeWithContentDescription("Lasso").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.SELECT }
        compose.onNodeWithContentDescription("Add to selection").performClick()                    // 1
        compose.waitUntil(5_000) { canvas().selectionMode == app.inkloom.settings.SelectionMode.ADD }
        compose.pickSubtool("Ellipse selection")                                                     // 2–3
        compose.waitUntil(5_000) { canvas().selectionShape == app.inkloom.settings.SelectionShape.ELLIPSE }
        assertEquals(EditorTool.SELECT, canvas().tool)
    }

    private fun canvas(): InkCanvasView {
        fun find(view: View): InkCanvasView? {
            if (view is InkCanvasView) return view
            if (view is ViewGroup) repeat(view.childCount) { find(view.getChildAt(it))?.let { result -> return result } }
            return null
        }
        return requireNotNull(find(compose.activity.window.decorView))
    }
}
