package app.inkloom

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.importer.BrushMetadataStore
import app.inkloom.model.EditorTool
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.PreferenceBrushPropertyPinStore
import app.inkloom.ui.BrushPopupTag
import app.inkloom.ui.ContextBarToolTag
import app.inkloom.ui.EditorPanelState
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

/**
 * The brush pop-up: list and settings in one window beside the button that opened it. Each test
 * counts its actions against the targets (brush switch 2, stabilization 3, pressure curve 4,
 * duplicate and tweak 5). Touches outside the pop-up cross Android's window dispatcher.
 */
class BrushPopupWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val clean = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false)
                .putBoolean("showPageRail", false).commit()
            context.getSharedPreferences("inkloom_brushes", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_brush_initial_states", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("brush_preset_sizes", Context.MODE_PRIVATE).edit().clear().commit()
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
    private val popup = hasTestTag(BrushPopupTag)
    private val gPen = "system-g-pen"

    @Test fun railBrushOpensBesideTheRailAndSwitchesBrushInTwoActions() {
        openNote()
        choose("Pen", "G Pen")
        val rail = screenBounds(compose.onNodeWithContentDescription("Pen").fetchSemanticsNode())

        compose.onNodeWithContentDescription("Pen").performClick()                                  // 1
        awaitPopup(true)
        val shown = popupBounds()
        val gap = with(compose.density) { 8f * density }
        assertTrue("near edge ${shown.left - rail.right} px from the rail button", shown.left - rail.right in -1f..gap)
        assertInsideWindow(shown)
        compose.onNodeWithContentDescription("Brush category Pen").assert(isSelected())
        tapBrush("Monoline")                                                                          // 2
        compose.waitUntil(5_000) { canvas().brushId == "system-monoline" }
        assertTrue("picking a brush keeps the pop-up open", isOpen())
        compose.onNodeWithContentDescription("Stabilization").assertExists()
    }

    @Test fun stabilizationTakesTwoActionsAndSavesInPlace() {
        openNote()
        choose("Pen", "G Pen")
        val penCount = shownIn("Pen").size

        compose.onNodeWithContentDescription("Pen").performClick()                                  // 1
        awaitPopup(true)
        setToOtherEnd("Stabilization")                                                                // 2
        compose.waitUntil(5_000) { savedBrushes().any { it.id == BrushInPlaceEdit.recordId(gPen) } }
        assertTrue("still open for the next change", isOpen())
        compose.onNodeWithContentDescription("Pen").performClick()                                  // 3 (optional)
        awaitPopup(false)
        assertEquals("edited in place, not copied", penCount, shownIn("Pen").size)
        assertTrue(shownIn("Pen").none { it.name.contains("Modified") })
    }

    @Test fun sizePressureCurveTakesFourActions() {
        openNote()
        choose("Pencil", "HB Pencil")
        val factory = BrushPresetV5Import.requirePreset(requireNotNull(SystemBrushCatalog.byId("system-hb-pencil")))

        compose.onNodeWithContentDescription("Pencil").performClick()                                  // 1
        awaitPopup(true)
        compose.onNodeWithContentDescription("Size dynamics").performClick()                          // 2
        compose.onNodeWithContentDescription("Pressure curve").performTouchInput {                    // 3
            down(center); moveBy(Offset(0f, -height * .25f)); moveBy(Offset(0f, -height * .1f)); up()
        }
        compose.waitForIdle()
        tapOutside(popupBounds())                                                                      // 4
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Pressure curve").isEmpty() }
        val saved = savedBrushes().single { it.id == BrushInPlaceEdit.recordId("system-hb-pencil") }
        assertNotEquals(factory.dynamics.pressure.widthCurve, BrushPresetV5Import.requirePreset(saved).dynamics.pressure.widthCurve)
    }

    @Test fun duplicateAndTweakTakesFourActions() {
        openNote()
        choose("Pen", "G Pen")
        compose.onNodeWithContentDescription("Pen").performClick()                                  // 1
        awaitPopup(true)
        revealBrush("G Pen")
        compose.onNodeWithContentDescription("Brush preset G Pen").performSemanticsAction(SemanticsActions.OnLongClick) // 2
        compose.onNodeWithText("Duplicate").performClick()                                            // 3
        compose.waitUntil(5_000) { savedBrushes().any { it.name == "G Pen copy" } }
        val copy = savedBrushes().single { it.name == "G Pen copy" }
        compose.waitUntil(5_000) { AppSettingsStore(context).load().persistentBrushPresetId == copy.id }
        setToOtherEnd("Stabilization")                                                                // 4
        compose.waitUntil(5_000) { savedBrushes().single { it.id == copy.id }.v5PresetJson != copy.v5PresetJson }
        assertEquals("the copy sits in its original's group", "Pen", copy.groupName)
        assertTrue("the original is untouched", savedBrushes().none { it.id == BrushInPlaceEdit.recordId(gPen) })
    }

    /** As in Clip Studio Paint, the drawing tools float no bar over the canvas: the pop-up and Tool property hold their settings. */
    @Test fun drawingToolsShowNoContextBar() {
        openNote()
        choose("Pen", "G Pen")
        compose.onAllNodesWithTag(ContextBarToolTag).assertCountEquals(0)
        compose.onNodeWithContentDescription("Eraser").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.ERASER }
        compose.onAllNodesWithTag(ContextBarToolTag).assertCountEquals(0)
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(ContextBarToolTag).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun eraserRetapOpensThePopupOnTheErasers() {
        openNote()
        compose.onNodeWithContentDescription("Eraser").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.ERASER }
        compose.onNodeWithContentDescription("Eraser").performClick()
        awaitPopup(true)
        compose.onAllNodesWithText("Eraser sub tools").let { assertTrue(it.isEmpty()) }
        revealBrushCategory(compose, "Brush category Erasers"); compose.waitForIdle()
        compose.onNodeWithContentDescription("Brush category Erasers").assert(isSelected())
        tapBrush("Soft Eraser")
        compose.waitUntil(5_000) { canvas().brushId == "system-soft-eraser" }
        assertEquals(EditorTool.ERASER, canvas().tool)
        assertTrue(isOpen())
    }

    @Test fun aTapOutsideOrAStrokeClosesIt() {
        openNote()
        choose("Pen", "G Pen")
        compose.onNodeWithContentDescription("Pen").performClick()
        awaitPopup(true)
        tapOutside(popupBounds())
        awaitPopup(false)
        // Past the moment in which the closing tap's own button press is ignored.
        SystemClock.sleep(400)
        compose.onNodeWithContentDescription("Pen").performClick()
        awaitPopup(true)
        val previous = canvas().lastBrushExecutionFingerprint?.strokeId
        strokeOutside(popupBounds())
        awaitPopup(false)
        compose.waitUntil(10_000) { canvas().lastBrushExecutionFingerprint?.strokeId?.let { it != previous } == true }
    }

    @Test fun thePinTurnsItIntoTheBrushesWindow() {
        openNote()
        choose("Pen", "G Pen")
        compose.onNodeWithContentDescription("Pen").performClick()
        awaitPopup(true)
        compose.onNodeWithContentDescription("Keep brushes open").performClick()
        awaitPopup(false)
        fun layout() = EditorPanelState(compose.activity).layout
        compose.waitUntil(5_000) { EditorPanel.BRUSHES in layout().open }
        assertTrue("a pinned window is placed", EditorPanel.BRUSHES in layout().placed)
        strokeOutside(Rect.Zero)
        compose.waitForIdle()
        assertTrue("it stays open while drawing", EditorPanel.BRUSHES in layout().open)
    }

    // Setup, not counted: make [brush] of [group] the current brush through the pop-up, then close it.
    private fun choose(group: String, brush: String) {
        // Each brush kind is a rail tool of its own: the first tap picks it, the next opens its pop-up.
        val tool = when (group) { "Pencil", "Crayon" -> "Pencil"; "Brush", "Watercolor" -> "Brush"; "Airbrush" -> "Airbrush"; "Decoration" -> "Decoration"; else -> "Pen" }
        compose.onNodeWithContentDescription(tool).performClick()
        compose.waitForIdle()
        if (!isOpen()) compose.onNodeWithContentDescription(tool).performClick()
        awaitPopup(true)
        revealBrushCategory(compose, "Brush category $group"); compose.waitForIdle()
        compose.onNodeWithContentDescription("Brush category $group").performClick()
        tapBrush(brush)
        compose.waitUntil(5_000) { isActive(brush) }
        compose.onNodeWithContentDescription(tool).performClick()
        awaitPopup(false)
        SystemClock.sleep(400)
    }

    private fun isActive(name: String) = AppSettingsStore(context).load().persistentBrushPresetId ==
        SystemBrushCatalog.brushes.firstOrNull { it.name == name }?.id

    private fun revealBrush(name: String) {
        val list = compose.onAllNodes(hasScrollToNodeAction() and hasContentDescription("Brush presets"))
        runCatching { list.onFirst().performScrollToNode(hasContentDescription("Brush preset $name")) }
        compose.waitForIdle()
    }

    private fun tapBrush(name: String) {
        revealBrush(name)
        compose.onNodeWithContentDescription("Brush preset $name").performClick()
        compose.waitForIdle()
    }

    /** A value bar's accessible set to the far end from where it is: one drag's worth. */
    private fun setToOtherEnd(label: String) {
        val node = compose.onNodeWithContentDescription(label)
        val info = requireNotNull(node.fetchSemanticsNode().config.getOrNull(SemanticsProperties.ProgressBarRangeInfo))
        val low = info.range.start + (info.range.endInclusive - info.range.start) * .15f
        val high = info.range.start + (info.range.endInclusive - info.range.start) * .85f
        val target = if (info.current > (low + high) / 2f) low else high
        node.performSemanticsAction(SemanticsActions.SetProgress) { it(target) }
        compose.waitForIdle()
    }

    private fun openNote() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(5_000) { runCatching { canvas() }.isSuccess }
        if (EditorPanel.BRUSHES in EditorPanelState(compose.activity).layout.open) {
            compose.onNodeWithContentDescription("Close brushes panel").performClick()
        }
    }

    private fun isOpen() = compose.onAllNodes(popup).fetchSemanticsNodes().isNotEmpty()
    private fun awaitPopup(open: Boolean) = compose.waitUntil(5_000) { isOpen() == open }
    private fun popupBounds(): Rect = screenBounds(compose.onNode(popup).fetchSemanticsNode())
    private fun screenBounds(node: SemanticsNode): Rect = Rect(node.positionOnScreen, node.size.toSize())

    private fun assertInsideWindow(bounds: Rect) {
        val frame = android.graphics.Rect()
        instrumentation.runOnMainSync { compose.activity.window.decorView.getWindowVisibleDisplayFrame(frame) }
        assertTrue("$bounds inside $frame", bounds.left >= frame.left - 1 && bounds.top >= frame.top - 1 &&
            bounds.right <= frame.right + 1 && bounds.bottom <= frame.bottom + 1)
    }

    /** A point on the canvas outside [avoid], in screen pixels. */
    private fun canvasPointOutside(avoid: Rect): Offset {
        val view = canvas()
        val location = IntArray(2)
        instrumentation.runOnMainSync { view.getLocationOnScreen(location) }
        val candidates = listOf(.9f to .2f, .9f to .5f, .5f to .2f, .2f to .2f, .9f to .08f, .5f to .08f).map { (x, y) ->
            Offset(location[0] + view.width * x, location[1] + view.height * y)
        }
        return candidates.firstOrNull { !avoid.inflate(8f).contains(it) } ?: candidates.first()
    }

    private fun tapOutside(avoid: Rect) {
        val point = canvasPointOutside(avoid)
        val time = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, point, time)
        event(MotionEvent.ACTION_UP, point, time)
        compose.waitForIdle()
    }

    private fun strokeOutside(avoid: Rect) {
        val start = canvasPointOutside(avoid)
        val time = SystemClock.uptimeMillis()
        event(MotionEvent.ACTION_DOWN, start, time, MotionEvent.TOOL_TYPE_STYLUS)
        repeat(16) {
            SystemClock.sleep(8)
            event(MotionEvent.ACTION_MOVE, start + Offset(-(it + 1) * 6f, (it + 1) * 4f), time, MotionEvent.TOOL_TYPE_STYLUS)
        }
        event(MotionEvent.ACTION_UP, start + Offset(-96f, 64f), time, MotionEvent.TOOL_TYPE_STYLUS)
        compose.waitForIdle()
    }

    private fun event(action: Int, point: Offset, down: Long, type: Int = MotionEvent.TOOL_TYPE_FINGER) {
        val motion = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = type }),
            arrayOf(MotionEvent.PointerCoords().apply { x = point.x; y = point.y; pressure = if (action == MotionEvent.ACTION_UP) 0f else .7f; size = .01f }),
            0, 0, 1f, 1f, 0, 0, if (type == MotionEvent.TOOL_TYPE_STYLUS) InputDevice.SOURCE_STYLUS else InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { assertTrue("window rejected input", instrumentation.uiAutomation.injectInputEvent(motion, true)) }
        finally { motion.recycle() }
    }

    private fun savedBrushes() = BrushMetadataStore(context).load()
    private fun shownIn(group: String) = BrushInPlaceEdit.visible(SystemBrushCatalog.brushes, savedBrushes()).filter { it.groupName == group }

    private fun canvas(): InkCanvasView {
        var result: InkCanvasView? = null
        instrumentation.runOnMainSync {
            fun visit(view: View) {
                if (view is InkCanvasView && view.isShown) result = view
                else if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
            }
            visit(compose.activity.window.decorView)
        }
        return requireNotNull(result)
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteractionCollection.isEmpty() = fetchSemanticsNodes().isEmpty()
