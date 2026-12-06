package app.inkloom

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.document.BrushAntiAlias
import app.inkloom.importer.BrushMetadataStore
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.PreferenceBrushPropertyPinStore
import app.inkloom.ui.AntiAliasRowTag
import app.inkloom.ui.BrushColumnCommandsTag
import app.inkloom.ui.ContextBarToolTag
import app.inkloom.ui.EditorPanelState
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/**
 * Clip Studio Paint's drawing tools: Pen, Pencil, Brush, Airbrush, Decoration, Eraser and Blend
 * are rail buttons of their own, each with its own groups and last brush, no bar over the canvas,
 * and a pop-up laid out as one column (group tabs, stroke rows, Tool property, commands).
 */
class BrushToolKindsWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    /** A rail saved before the drawing tools were split, for the test that migrates it; stored before the app starts. */
    private val formerRail = "PEN,HIGHLIGHTER,ERASER,|,SELECT,EYEDROPPER,FILL,GRADIENT,SMUDGE,LIQUIFY,CORRECT_LINE,RULER,FRAME,|,SHAPE,TEXT,NOTE,LINK,IMAGE,LASER"
    private val clean = TestRule { base, description -> object : Statement() {
        override fun evaluate() {
            val savedRail = formerRail.takeIf { description.methodName == "aRailSavedBeforeTheSplitGetsTheNewToolsWherePenWas" }
            val storedBrushes = if (description.methodName == "aGroupMovesToAnotherToolFromItsLongPress")
                listOf(userBrush("fav-1", "Soft round", "Favourites")) else emptyList()
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false)
                .putBoolean("showPageRail", false).apply { savedRail?.let { putString("toolPaletteLayout", it) } }.commit()
            context.getSharedPreferences("inkloom_brushes", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_brush_initial_states", Context.MODE_PRIVATE).edit().clear().commit()
            if (storedBrushes.isNotEmpty()) BrushMetadataStore(context).save(storedBrushes)
            resetNotebookTestLibrary(context)
            PreferenceBrushPropertyPinStore.of(context).clear()
            try { base.evaluate() } finally {
                context.getSharedPreferences("inkloom_brushes", Context.MODE_PRIVATE).edit().clear().commit()
                PreferenceBrushPropertyPinStore.of(context).clear()
            }
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(clean).around(compose)

    private val context get() = instrumentation.targetContext
    private val drawingTools = listOf("Pen", "Pencil", "Brush", "Airbrush", "Decoration", "Eraser", "Blend")

    @Test fun theDrawingToolsFloatNoBarAndOtherToolsKeepIt() {
        openNote()
        drawingTools.forEach { tool ->
            rail(tool).performClick(); compose.waitForIdle()
            if (compose.brushPopupOpen()) compose.closeBrushPopup(tool)
            compose.onAllNodesWithTag(ContextBarToolTag).assertCountEquals(0)
        }
        rail("Paint bucket").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(ContextBarToolTag).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun eachToolReturnsToTheBrushItLastDrewWith() {
        openNote()
        rail("Pencil").performClick()
        compose.waitUntil(5_000) { brushId() == "system-technical-pencil" || kindOf(brushId()) == BrushToolKind.PENCIL }
        compose.openBrushPopup("Pencil")
        pickBrush("Pencil", "6B Pencil")
        compose.closeBrushPopup("Pencil")
        rail("Pen").performClick()
        compose.waitUntil(5_000) { brushId() == "system-g-pen" }
        assertEquals(EditorTool.PEN, canvas().tool)
        rail("Pencil").performClick()
        compose.waitUntil(5_000) { brushId() == "system-6b-pencil" }
        assertEquals("system-6b-pencil", AppSettingsStore(context).load().brushKindBrushes[BrushToolKind.PENCIL])
    }

    @Test fun aSecondTapShowsOnlyThatToolsGroups() {
        openNote()
        compose.openBrushPopup("Pencil")
        listOf("Brush category Pencil", "Brush category Crayon").forEach { revealTab(it); has(it) }
        listOf("Brush category Pen", "Brush category Erasers", "Brush category Recent", "Brush category All").forEach { hasNot(it) }
        compose.closeBrushPopup("Pencil")
        compose.openBrushPopup("Eraser")
        has("Brush category Erasers")
        hasNot("Brush category Pencil")
    }

    @Test fun theColumnHasIconTabsStrokeRowsToolPropertyAndCommands() {
        openNote()
        compose.openBrushPopup()
        has("Brush group tabs")
        compose.onAllNodes(hasTestTag(BrushColumnCommandsTag)).assertCountEquals(1)
        listOf("Import brushes", "Duplicate brush", "Delete brush").forEach { has(it) }
        compose.onAllNodes(hasTestTag(AntiAliasRowTag)).assertCountEquals(1)
        compose.onNode(inBrushPopup(hasContentDescription("Anti-aliasing Strong"))).performClick()
        compose.waitUntil(5_000) { saved(BrushInPlaceEdit.recordId("system-g-pen"))?.antiAliasMode == BrushAntiAlias.STRONG }
        assertEquals("the record stands in for G Pen", "system-g-pen", saved(BrushInPlaceEdit.recordId("system-g-pen"))?.derivedFromFactoryId)
        compose.onNode(inBrushPopup(hasContentDescription("Duplicate brush"))).performClick()
        compose.waitUntil(5_000) { BrushMetadataStore(context).load().count { it.groupName == "Pen" } >= 2 }
    }

    @Test fun aGroupMovesToAnotherToolFromItsLongPress() {
        openNote()
        compose.openBrushPopup("Brush")
        revealTab("Brush group Favourites")
        compose.onNode(inBrushPopup(hasContentDescription("Brush group Favourites"))).performSemanticsAction(SemanticsActions.OnLongClick)
        compose.onNodeWithText("Move to tool").performClick()
        compose.onAllNodes(hasText("Pen") and hasClickAction()).onFirst().performClick()
        compose.waitUntil(5_000) { AppSettingsStore(context).load().brushGroupKinds["Favourites"] == BrushToolKind.PEN }
        compose.closeBrushPopup("Brush")
        compose.openBrushPopup("Pen")
        revealTab("Brush group Favourites")
        has("Brush group Favourites")
    }

    @Test fun aRailSavedBeforeTheSplitGetsTheNewToolsWherePenWas() {
        openNote()
        val order = listOf("Pen", "Pencil", "Brush", "Airbrush", "Decoration", "Marker", "Eraser", "Select")
        val tops = order.map { rail(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals("rail order $order", tops.sorted(), tops)
    }

    private fun rail(label: String) = compose.onAllNodes(hasContentDescription(label) and hasClickAction()).onFirst()

    private fun has(label: String) = assertTrue("$label is shown",
        compose.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty())

    private fun hasNot(label: String) = assertTrue("$label is not shown",
        compose.onAllNodes(inBrushPopup(hasContentDescription(label))).fetchSemanticsNodes().isEmpty())

    /** Scrolls the pop-up's group tabs to [label], without switching tools as [revealBrushCategory] may. */
    private fun revealTab(label: String) {
        val tabs = compose.onAllNodes(hasScrollToNodeAction() and hasContentDescription("Brush group tabs"))
        runCatching { tabs.onFirst().performScrollToNode(hasContentDescription(label)) }
        compose.waitForIdle()
    }

    private fun pickBrush(group: String, name: String) {
        revealTab("Brush category $group")
        compose.onNode(inBrushPopup(hasContentDescription("Brush category $group"))).performClick()
        val list: SemanticsMatcher = hasScrollToNodeAction() and hasContentDescription("Brush presets")
        runCatching { compose.onAllNodes(list).onFirst().performScrollToNode(hasContentDescription("Brush preset $name")) }
        compose.onNode(inBrushPopup(hasContentDescription("Brush preset $name"))).performClick()
        compose.waitUntil(5_000) { brushId() == app.inkloom.model.SystemBrushCatalog.brushes.first { it.name == name }.id }
    }

    private fun userBrush(id: String, name: String, group: String) = BrushPresetV5Import.createUserRecord(ImportedBrush(
        id = id, name = name, format = BrushFormat.INKLOOM, compatibility = Compatibility.COMPLETE, sizeBytes = 0,
        report = emptyList(), groupName = group))

    private fun saved(id: String) = BrushMetadataStore(context).load().firstOrNull { it.id == id }
    private fun brushId() = AppSettingsStore(context).load().persistentBrushPresetId
    private fun kindOf(id: String) = app.inkloom.model.SystemBrushCatalog.byId(id)?.let { app.inkloom.settings.BrushToolKinds.of(it, emptyMap()) }

    private fun openNote() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(5_000) { runCatching { canvas() }.isSuccess }
        if (EditorPanel.BRUSHES in EditorPanelState(compose.activity).layout.open) {
            compose.onAllNodes(hasContentDescription("Close brushes panel")).onFirst().performClick()
        }
    }

    private fun canvas(): InkCanvasView {
        var result: InkCanvasView? = null
        instrumentation.runOnMainSync {
            fun visit(view: android.view.View) {
                if (view is InkCanvasView && view.isShown) result = view
                else if (view is android.view.ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            visit(compose.activity.window.decorView)
        }
        return requireNotNull(result)
    }
}
