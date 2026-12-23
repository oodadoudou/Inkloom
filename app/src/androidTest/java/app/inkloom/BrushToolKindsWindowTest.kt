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
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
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
import app.inkloom.ui.ToolPopupTag
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.BrushTree
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import app.inkloom.ui.ContextBarToolTag
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/**
 * The drawing tools: Pen, Pencil, Brush, Airbrush, Decoration, Eraser and Blend
 * are rail buttons of their own, each with its last brush and no bar over the canvas; a second tap
 * shows the brush's category in the Brushes panel instead of a second list of brushes.
 */
class BrushToolKindsWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    /** A rail saved before the drawing tools were split, for the test that migrates it; stored before the app starts. */
    private val formerRail = "PEN,HIGHLIGHTER,ERASER,|,SELECT,EYEDROPPER,FILL,GRADIENT,SMUDGE,LIQUIFY,CORRECT_LINE,RULER,FRAME,|,SHAPE,TEXT,NOTE,LINK,IMAGE,LASER"
    private val clean = TestRule { base, description -> object : Statement() {
        override fun evaluate() {
            val savedRail = formerRail.takeIf { description.methodName == "aRailSavedBeforeTheSplitGetsTheNewToolsWherePenWas" }
            val storedBrushes = emptyList<ImportedBrush>()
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
            compose.onAllNodesWithTag(ContextBarToolTag).assertCountEquals(0)
        }
        rail("Paint bucket").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(ContextBarToolTag).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun eachToolReturnsToTheBrushItLastDrewWith() {
        openNote()
        rail("Pencil").performClick()
        compose.waitUntil(5_000) { kindOf(brushId()) == BrushToolKind.PENCIL }
        pickBrush("6B Pencil")
        rail("Pen").performClick()
        compose.waitUntil(5_000) { brushId() == "system-g-pen" }
        assertEquals(EditorTool.PEN, canvas().tool)
        rail("Pencil").performClick()
        compose.waitUntil(5_000) { brushId() == "system-6b-pencil" }
        assertEquals("system-6b-pencil", AppSettingsStore(context).load().brushKindBrushes[BrushToolKind.PENCIL])
    }

    /** A second tap on a drawing tool opens no pop-up of brushes: the Brushes panel shows the brush's category. */
    @Test fun aSecondTapShowsTheBrushsCategoryInTheBrushesPanel() {
        openNote()
        rail("Pencil").performClick()
        compose.waitUntil(5_000) { kindOf(brushId()) == BrushToolKind.PENCIL }
        // Another tab is showing, so the second tap has somewhere to go back from.
        showBrushTab(compose, "My brushes")
        compose.waitUntil(5_000) { tree()?.let { it.open != it.locate(brushId()) } == true }
        rail("Pencil").performClick()
        compose.waitUntil(5_000) { brushTreeShown(compose) }
        compose.onAllNodesWithTag(ToolPopupTag).assertCountEquals(0)
        compose.waitUntil(5_000) { tree()?.let { it.open == it.locate(brushId()) } == true }
        val pencil = SystemBrushCatalog.byId(brushId())!!.name
        revealBrushCategory(compose, "Brush preset $pencil"); compose.waitForIdle()
        assertTrue("the brush in use is marked", compose.onAllNodes(inBrushTree(hasContentDescription("Brush preset $pencil")) and isSelected())
            .fetchSemanticsNodes().isNotEmpty())

        rail("Eraser").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.ERASER }
        rail("Eraser").performClick()
        compose.waitUntil(5_000) { tree()?.let { it.open == it.locate(brushId()) } == true && kindOf(brushId()) == BrushToolKind.ERASER }
        compose.onAllNodesWithTag(ToolPopupTag).assertCountEquals(0)
    }

    /** Tool property holds the brush's anti-aliasing; holding a brush in the tree offers its commands. */
    @Test fun toolPropertyHoldsAntiAliasingAndTheTreeTheBrushCommands() {
        openNote()
        compose.openBrushPopup()
        compose.onAllNodes(inBrushPopup(hasTestTag(AntiAliasRowTag))).assertCountEquals(1)
        compose.onNode(inBrushPopup(hasContentDescription("Anti-aliasing Strong"))).performScrollTo().performClick()
        compose.waitUntil(5_000) { saved(BrushInPlaceEdit.recordId("system-g-pen"))?.antiAliasMode == BrushAntiAlias.STRONG }
        assertEquals("the record stands in for G Pen", "system-g-pen", saved(BrushInPlaceEdit.recordId("system-g-pen"))?.derivedFromFactoryId)

        val before = BrushMetadataStore(context).load().size
        revealBrushCategory(compose, "Brush preset G Pen"); compose.waitForIdle()
        compose.onAllNodes(inBrushTree(hasContentDescription("Brush preset G Pen"))).onFirst().performTouchInput { longClick() }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("1 selected").fetchSemanticsNodes().isNotEmpty() }
        listOf("New category", "Move to", "Copy to", "Remove from this category", "Export as brush pack").forEach { action ->
            assertTrue("$action is offered", compose.onAllNodesWithContentDescription(action).fetchSemanticsNodes().isNotEmpty())
        }
        compose.onNode(hasContentDescription("More for this brush")).performClick()
        compose.onNodeWithContentDescription("Duplicate").performClick()
        compose.waitUntil(5_000) { BrushMetadataStore(context).load().size > before }
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("1 selected").fetchSemanticsNodes().isEmpty() }
    }

    @Test fun aRailSavedBeforeTheSplitGetsTheNewToolsWherePenWas() {
        openNote()
        val order = listOf("Pen", "Pencil", "Brush", "Airbrush", "Decoration", "Marker", "Eraser", "Marquee")
        // The toolbox is a grid: its reading order is row by row, left to right in a row.
        val places = order.map { rail(it).fetchSemanticsNode().boundsInRoot.let { b -> b.top to b.left } }
        assertEquals("rail order $order", places.sortedWith(compareBy({ it.first }, { it.second })), places)
    }

    private fun rail(label: String) = compose.onAllNodes(hasContentDescription(label) and hasClickAction()).onFirst()

    private fun tree() = BrushTree.decode(AppSettingsStore(context).load().brushTree)

    /** Picks the factory brush [name] from the Brushes panel, as a user would. */
    private fun pickBrush(name: String) {
        revealBrushCategory(compose, "Brush preset $name"); compose.waitForIdle()
        compose.onAllNodes(inBrushTree(hasContentDescription("Brush preset $name"))).onFirst().performClick()
        compose.waitUntil(5_000) { brushId() == SystemBrushCatalog.brushes.first { it.name == name }.id }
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
