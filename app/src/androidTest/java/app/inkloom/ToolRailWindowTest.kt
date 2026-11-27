package app.inkloom

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.model.EditorTool
import app.inkloom.ui.InkCanvasView
import app.inkloom.settings.AppSettingsStore
import app.inkloom.settings.ToolbarDock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement

class ToolRailWindowTest {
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

    @Test fun verticalRailExposesEveryToolAndActivatesPaintBucket() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        listOf("Pen", "Pencil", "Brush", "Airbrush", "Decoration", "Marker", "Eraser", "Select", "Magic wand", "Eyedropper", "Paint bucket",
            "Gradient", "Blend", "Clone stamp", "Liquify", "Correct line", "Shape", "Text", "Note",
            "Link", "Image", "Laser pointer").forEach { label ->
            compose.onNodeWithContentDescription(label).assertExists()
        }
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        assertEquals(EditorTool.FILL, canvas().tool)
    }

    /** The rail's Pen, tapped when it is the current tool, opens the brush pop-up with its group tabs; a second tap closes it. */
    @Test fun railBrushOpensTheBrushPopup() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        compose.waitUntil(5_000) { runCatching { canvas() }.isSuccess }
        if (canvas().tool != EditorTool.PEN) compose.onNodeWithContentDescription("Pen").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.PEN }
        fun popupOpen() = compose.onAllNodesWithTag(app.inkloom.ui.BrushPopupTag).fetchSemanticsNodes().isNotEmpty()
        fun libraryOpen() = app.inkloom.settings.EditorPanel.BRUSHES in app.inkloom.ui.EditorPanelState(compose.activity).layout.open
        val libraryBefore = libraryOpen()

        compose.onNodeWithContentDescription("Pen").performClick()

        compose.waitUntil(5_000) { popupOpen() }
        assertEquals("the pop-up is not the Brushes window", libraryBefore, libraryOpen())
        compose.onAllNodesWithContentDescription("Brush group tabs").onFirst().assertExists()
        revealBrushCategory(compose, "Brush category Pen"); compose.waitForIdle()
        compose.onAllNodesWithContentDescription("Brush category Pen").onFirst().assertExists()
        compose.onAllNodesWithText("Brush library").assertCountEquals(0)
        compose.onNodeWithContentDescription("Pen").performClick()
        compose.waitUntil(5_000) { !popupOpen() }
    }

    /** Like Clip Studio Paint and Photoshop, the magic wand and the clone stamp are tools of their own. */
    @Test fun magicWandAndCloneStampAreRailTools() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        val store = app.inkloom.settings.AppSettingsStore(compose.activity)
        compose.onNodeWithContentDescription("Magic wand").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.SELECT && store.load().selectionShape == app.inkloom.settings.SelectionShape.MAGIC_WAND }
        compose.onNodeWithTag(app.inkloom.ui.ContextBarToolTag).assertTextContains("Magic wand")
        compose.onNodeWithContentDescription("Select").performClick()
        compose.waitUntil(5_000) { store.load().selectionShape == app.inkloom.settings.SelectionShape.FREEFORM }
        compose.onNodeWithContentDescription("Clone stamp").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.SMUDGE && store.load().persistentBrushPresetId == "system-blend-copy-stamp" }
        compose.onNodeWithContentDescription("Blend").performClick()
        compose.waitUntil(5_000) { canvas().tool == EditorTool.SMUDGE && store.load().persistentBrushPresetId != "system-blend-copy-stamp" }
    }

    @Test fun draggingRailToRightEdgeDocksAndCancelRestoresPlacement() {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        fun handle(): Offset {
            val node = compose.onAllNodesWithContentDescription("Drag toolbar").onFirst().fetchSemanticsNode()
            return node.boundsInWindow.center + node.positionOnScreen - node.positionInWindow
        }
        fun drag(end: Offset, cancel: Boolean = false) {
            val start = handle()
            val down = SystemClock.uptimeMillis()
            fun packet(action: Int, point: Offset) {
                val motion = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, point.x, point.y, 0)
                motion.source = InputDevice.SOURCE_TOUCHSCREEN
                try { assertTrue(instrumentation.uiAutomation.injectInputEvent(motion, true)) }
                finally { motion.recycle() }
            }
            packet(MotionEvent.ACTION_DOWN, start)
            for (index in 1..24) {
                packet(MotionEvent.ACTION_MOVE, start + (end - start) * (index / 24f))
                SystemClock.sleep(16)
            }
            packet(if (cancel) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP, end)
            compose.waitForIdle()
        }
        val screenWidth = compose.activity.resources.displayMetrics.widthPixels.toFloat()
        // Docked like a palette: flush against the edge from the top of the canvas area, with the page area beside it.
        fun dockedBounds() = compose.onNodeWithTag("tool-dock").fetchSemanticsNode().boundsInWindow
        fun canvasBounds(): android.graphics.Rect = android.graphics.Rect().also { canvas().getGlobalVisibleRect(it) }
        compose.waitForIdle()
        if (AppSettingsStore(compose.activity).load().toolbarDock == ToolbarDock.LEFT) {
            assertEquals(0f, dockedBounds().left, 1.5f)
            assertTrue("the page area starts beside the docked rail", canvasBounds().left >= dockedBounds().right - 1.5f)
        }
        drag(Offset(screenWidth - 35f, handle().y))
        assertEquals(ToolbarDock.RIGHT, AppSettingsStore(compose.activity).load().toolbarDock)
        compose.waitForIdle()
        val docked = dockedBounds()
        // The right edge of the canvas area: the panel rail keeps the window's own edge.
        val panelRailLeft = compose.onNodeWithContentDescription("Brushes").fetchSemanticsNode().boundsInWindow.left
        assertTrue("docked against the panel rail: ${docked.right} vs $panelRailLeft", docked.right <= panelRailLeft + 1.5f && docked.right >= panelRailLeft - 12f)
        assertTrue("docked along the whole edge: ${docked.height} of ${compose.onRoot().fetchSemanticsNode().boundsInWindow.height}", docked.height > 500f)
        assertTrue("the page area ends beside the docked rail", canvasBounds().right <= docked.left + 1.5f)
        drag(Offset(screenWidth / 2f, handle().y), cancel = true)
        assertEquals(ToolbarDock.RIGHT, AppSettingsStore(compose.activity).load().toolbarDock)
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
