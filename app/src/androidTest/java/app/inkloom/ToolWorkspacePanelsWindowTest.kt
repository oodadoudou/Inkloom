package app.inkloom

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import app.inkloom.settings.AppSettings
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.SelectionShape
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.GradientKind
import app.inkloom.ui.EditorPanelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

class ToolWorkspacePanelsWindowTest {
    @Test fun liquifyToolPropertyShowsRealForceDistortionAndMomentumControls() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Tool property view").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Liquify").performClick()
        // The context bar shows the pinned Force too; this checks the Tool property view's own rows.
        compose.onNode(hasText("Force") and inEditorPanel).assertExists()
        compose.onNode(hasTestTag(app.inkloom.ui.ToolSettingsMoreTag) and inEditorPanel).performScrollTo().performClick()
        compose.onNode(hasText("Distortion") and inEditorPanel).assertExists()
        compose.onNode(hasText("Momentum") and inEditorPanel).assertExists()
    }

    private val inEditorPanel = SemanticsMatcher("inside an editor panel") { node ->
        generateSequence(node.parent) { it.parent }.any {
            it.config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.TestTag) { null }?.startsWith("editor-panel-") == true
        }
    }

    @Test fun fillToolPropertyTogglesLockedAndEditingLayerReferenceExclusions() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Tool property view").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.onNodeWithTag(app.inkloom.ui.ToolSettingsMoreTag).performScrollTo().performClick()
        compose.onNodeWithText("Exclude draft layers").assertExists()
        compose.onNodeWithText("Exclude locked layers").performScrollTo().performClick()
        compose.onNodeWithText("Exclude editing layer").performScrollTo().performClick()
        compose.onNodeWithText("Exclude paper").performScrollTo().performClick()
        compose.onNodeWithText("Exclude imported page background").performScrollTo().performClick()
        compose.onNodeWithText("Exclude text").performScrollTo().performClick()
        compose.waitUntil(5_000) { AppSettingsStore(compose.activity).load().let {
            it.excludeLockedLayersFromReference && it.excludeActiveLayerFromReference &&
                it.excludePaperFromReference && it.excludeImportedBackgroundFromReference && it.excludeTextFromReference } }
        compose.runOnIdle {
            fun find(view: android.view.View): app.inkloom.ui.InkCanvasView? {
                if (view is app.inkloom.ui.InkCanvasView && view.isShown) return view
                if (view is android.view.ViewGroup) for (i in 0 until view.childCount) find(view.getChildAt(i))?.let { return it }
                return null
            }
            val canvas = requireNotNull(find(compose.activity.window.decorView))
            assertTrue(canvas.excludePaperFromReference)
            assertTrue(canvas.excludeImportedBackgroundFromReference)
            assertTrue(canvas.excludeTextFromReference)
            assertTrue(canvas.renderTextFreeReferenceLayer != null)
        }
    }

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

    @Test fun actionsOpenDockableSubtoolsAndSelectionChoiceChangesTheRealTool() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Sub tools view").performClick()
        compose.onNodeWithText("Done").performClick()
        assertTrue(EditorPanel.SUBTOOLS in EditorPanelState(compose.activity).layout.open)
        compose.onNodeWithContentDescription("Selection").performClick()
        compose.onNodeWithText("Magic wand").performClick()
        compose.waitForIdle()
        assertEquals(SelectionShape.MAGIC_WAND, AppSettingsStore(compose.activity).load().selectionShape)
    }

    @Test fun gradientPresetSavedFromToolControlsSurvivesReopeningThePanel() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Gradient").performClick()
        compose.openToolPopup()
        compose.onNodeWithContentDescription("Gradient presets").performClick()
        compose.onNodeWithTag("gradient-preset-save").performClick()
        compose.onNodeWithTag("gradient-preset-name").performTextInput("Comic shade")
        compose.onNodeWithTag("gradient-preset-confirm").performClick()
        compose.waitForIdle()
        assertEquals("Comic shade", AppSettingsStore(compose.activity).load().gradientPresets.presets.single().name)
        compose.closeToolPopup()
        compose.openToolPopup()
        compose.onNodeWithTag("gradient-preset-choose").performClick()
        compose.onNodeWithText("Comic shade").performClick()
        compose.waitForIdle()
        assertEquals(1, AppSettingsStore(compose.activity).load().gradientPresets.presets.size)
        // Built-in gradients apply like saved ones but never enter the user library.
        compose.onNodeWithTag("gradient-preset-choose").performClick()
        compose.onNodeWithText("Sky").performClick()
        compose.waitForIdle()
        val applied = AppSettingsStore(compose.activity).load()
        assertEquals(listOf(0xFF2E6FD8L, 0xFF7FB8F0L, 0xFFE8F4FFL).drop(1), applied.gradientStops.drop(1).map { it.colorArgb })
        assertEquals(1, applied.gradientPresets.presets.size)
        compose.onNodeWithTag("gradient-preset-choose").assertTextContains("Sky")
    }

    @Test fun toolbarReactivatesBrushTabBeforeClosingItAndLeavesSiblingOpen() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Sub tools view").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Brushes").performClick()
        val focused = EditorPanelState(compose.activity).layout
        assertTrue(EditorPanel.BRUSHES in focused.open)
        assertTrue(EditorPanel.SUBTOOLS in focused.open)
        compose.onNodeWithContentDescription("Brushes").performClick()
        val closed = EditorPanelState(compose.activity).layout
        assertTrue(EditorPanel.BRUSHES !in closed.open)
        assertTrue(EditorPanel.SUBTOOLS in closed.open)
    }

    @Test fun subtoolPaletteChangesGradientAndLineCorrectionModes() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Sub tools view").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Gradient").performClick()
        compose.onNodeWithText("Diamond").performClick()
        compose.waitForIdle()
        assertEquals(GradientKind.DIAMOND, AppSettingsStore(compose.activity).load().gradientKind)
        compose.onNodeWithContentDescription("Correct line").performClick()
        compose.onNodeWithText("Simplify").performClick()
        compose.waitForIdle()
        assertEquals(CorrectLineMode.SIMPLIFY, AppSettingsStore(compose.activity).load().correctLineMode)
    }

    @Test fun toolPropertiesPaletteChangesActiveGradientSetting() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Tool property view").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithContentDescription("Gradient").performClick()
        compose.onNodeWithTag(app.inkloom.ui.ToolSettingsMoreTag).performScrollTo().performClick()
        compose.onNodeWithText("Dither").performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(false, AppSettingsStore(compose.activity).load().gradientDither)
    }

    @Test fun longPressDragMovesToolAcrossPaletteGroupSeparatorAndPersistsIt() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Tool property view").performClick()
        compose.onNodeWithText("Done").performClick()
        // The organizer lives in the tool rail's own menu, not in Tool Settings.
        compose.onNodeWithContentDescription("More tools").performClick()
        compose.onNodeWithText("Customize tool rail").performScrollTo().performClick()
        val brush = compose.onNodeWithContentDescription("Reorder tool Pen")
        val selection = compose.onNodeWithContentDescription("Reorder tool Selection")
        val distance = selection.fetchSemanticsNode().boundsInRoot.center.y - brush.fetchSemanticsNode().boundsInRoot.center.y
        brush.performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(Offset(0f, distance - 35f), 700)
            up()
        }
        compose.waitForIdle()
        val entries = app.inkloom.settings.ToolPaletteLayout.decode(AppSettingsStore(compose.activity).load().toolPaletteLayout)
        val brushIndex = entries.indexOf(app.inkloom.settings.ToolPaletteEntry.Tool(app.inkloom.model.EditorTool.PEN))
        val firstSeparator = entries.indexOf(app.inkloom.settings.ToolPaletteEntry.Separator)
        assertTrue("Pen must cross the first separator, above Selection", brushIndex < firstSeparator)
    }
}
