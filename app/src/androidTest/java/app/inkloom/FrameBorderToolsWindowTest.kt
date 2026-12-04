package app.inkloom

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.FrameShapes
import app.inkloom.document.FrameToolMode
import app.inkloom.document.InkLayer
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Frame border sub tools: ellipse, polyline, pen, cut and edit; layers outside the frame; frame materials. */
class FrameBorderToolsWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val fixture = TestRule { base, _ -> object : Statement() {
        override fun evaluate() {
            val context = ApplicationProvider.getApplicationContext<Context>()
            context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
            context.getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE).edit().clear()
                .putString("language", "ENGLISH").putInt("studioWorkspaceVersion", 2)
                .putBoolean("showBrushPanel", false).putBoolean("showLayerPanel", false).putBoolean("showPageRail", false).commit()
            resetNotebookTestLibrary(context)
            base.evaluate()
        }
    } }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(fixture).around(compose)

    @Test fun framesAreDrawnInEveryShapeCutAndEdited() {
        val view = openFrameFolder()
        val bounds = pageScreenBounds(view)
        fun at(x: Float, y: Float) = Offset(bounds.left + bounds.width() * x, bounds.top + bounds.height() * y)
        compose.onNodeWithContentDescription("Frame border").performClick()
        compose.waitForIdle()

        useMode(view, FrameToolMode.ELLIPSE)
        stroke(listOf(at(.2f, .2f), at(.45f, .4f)))
        compose.waitUntil(10_000) { frames().size == 2 }
        assertEquals(FrameShapes.ELLIPSE_SIDES, frames().last().count)

        useMode(view, FrameToolMode.POLYLINE)
        listOf(at(.55f, .2f), at(.8f, .2f), at(.7f, .4f), at(.55f, .2f)).forEach { tap(it) }
        compose.waitUntil(10_000) { frames().size == 3 }
        assertEquals(3, frames().last().count)

        useMode(view, FrameToolMode.PEN)
        stroke((0..24).map { i -> val a = 2 * PI * i / 24; at(.3f + .1f * cos(a).toFloat(), .7f + .08f * sin(a).toFloat()) })
        compose.waitUntil(10_000) { frames().size == 4 }
        assertTrue(frames().last().count >= 6)

        // A straight division through the polyline frame.
        useMode(view, FrameToolMode.DIVIDE)
        stroke(listOf(at(.67f, .15f), at(.68f, .45f)))
        compose.waitUntil(10_000) { frames().size == 5 }

        // Drag the page frame's top-left corner inwards.
        val before = frames().first()
        val corner = (0 until before.count).minBy { before.x(it) + before.y(it) }
        useMode(view, FrameToolMode.EDIT)
        stroke(listOf(at(before.x(corner), before.y(corner)), at(before.x(corner) + .05f, before.y(corner) + .05f)))
        compose.waitUntil(10_000) { frames().first().points != before.points }
        assertTrue(frames().first().x(corner) > before.x(corner))
    }

    @Test fun aLayerCanShowOutsideTheFrameAndFramesBecomeMaterials() {
        openFrameFolder()
        val folder = requireNotNull(folder())
        val content = model().currentPage()!!.layers.first { it.parentId == folder.id && it.frameBorderOf == null }
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.onAllNodesWithContentDescription("Layer actions")[layerRow(content.name)].performClick()
        compose.onNodeWithText("Show outside frame").performClick()
        compose.waitUntil(10_000) { layer(content.id)?.outsideFrame == true }
        compose.onAllNodesWithContentDescription("Layer actions")[layerRow(content.name)].performClick()
        compose.onNodeWithText("Mask outside frame").performClick()
        compose.waitUntil(10_000) { layer(content.id)?.outsideFrame == false }

        openMaterials()
        compose.onNodeWithContentDescription("Material name").performTextReplacement("One panel")
        compose.onNodeWithText("Frames").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Registered \"One panel\"").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("One panel").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Place").fetchSemanticsNodes().isNotEmpty() }
        compose.onAllNodesWithText("Place").onFirst().performClick()
        compose.waitUntil(10_000) { model().currentPage()!!.layers.count { it.frame != null } == 2 }
        val placed = model().currentPage()!!.layers.last { it.frame != null }
        assertNotEquals(folder.id, placed.id)
        assertEquals(folder.frame!!.frames.single().points, placed.frame!!.frames.single().points)
    }

    private fun openFrameFolder(): InkCanvasView {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        val view = canvas()
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.onNodeWithContentDescription("Add vector, fill, gradient or tone layer").performClick()
        compose.onNodeWithText("Frame border folder…").performClick()
        compose.onNodeWithText("OK").performClick()
        compose.waitUntil(10_000) { folder() != null }
        val created = requireNotNull(folder())
        compose.waitUntil(5_000) { model().currentPage()!!.layers.firstOrNull { it.id == view.activeLayerId }?.parentId == created.id }
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.waitForIdle()
        return view
    }

    /** The host sets the sub tool from the settings on each recomposition; between edits nothing recomposes it. */
    private fun useMode(view: InkCanvasView, mode: FrameToolMode) {
        compose.waitForIdle()
        // Frames drawn here join the open folder (Create frame's Add to selected folder).
        instrumentation.runOnMainSync { view.frameTool.mode = mode; view.frameTool.newFolders = false }
    }

    private fun folder(): InkLayer? = model().currentPage()?.layers?.firstOrNull { it.frame != null }
    private fun frames() = requireNotNull(folder()?.frame).frames
    private fun layer(id: String) = model().currentPage()?.layers?.firstOrNull { it.id == id }

    private fun openMaterials() {
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Notebook").performClick()
        compose.onNodeWithText("Materials…").performScrollTo().performClick()
    }

    /** Index of a layer row among the rows' action buttons (rows are listed top layer first). */
    private fun layerRow(name: String): Int {
        val rows = compose.onAllNodesWithContentDescription("Layer actions").fetchSemanticsNodes()
        val target = compose.onAllNodesWithText(name).fetchSemanticsNodes().first().boundsInRoot.center.y
        return rows.indices.minBy { kotlin.math.abs(rows[it].boundsInRoot.center.y - target) }
    }

    private fun model() = androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java]

    private fun pageScreenBounds(view: InkCanvasView): android.graphics.RectF {
        val location = IntArray(2)
        var scale = 1f to 1f
        instrumentation.runOnMainSync { view.getLocationOnScreen(location); scale = view.scaleX to view.scaleY }
        return android.graphics.RectF(location[0].toFloat(), location[1].toFloat(),
            location[0] + view.width * scale.first, location[1] + view.height * scale.second)
    }

    private fun tap(point: Offset) {
        val down = SystemClock.uptimeMillis()
        motion(MotionEvent.ACTION_DOWN, point, down)
        SystemClock.sleep(30)
        motion(MotionEvent.ACTION_UP, point, down)
        compose.waitForIdle()
    }

    private fun stroke(points: List<Offset>) {
        val down = SystemClock.uptimeMillis()
        motion(MotionEvent.ACTION_DOWN, points.first(), down)
        points.zipWithNext().forEach { (from, to) ->
            for (i in 1..6) { SystemClock.sleep(8); motion(MotionEvent.ACTION_MOVE, from + (to - from) * (i / 6f), down) }
        }
        motion(MotionEvent.ACTION_UP, points.last(), down)
        compose.waitForIdle()
    }

    private fun motion(action: Int, point: Offset, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1,
            arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }),
            arrayOf(MotionEvent.PointerCoords().apply { x = point.x; y = point.y; pressure = if (action == MotionEvent.ACTION_UP) 0f else .7f; size = .01f }),
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        try { assertTrue(instrumentation.uiAutomation.injectInputEvent(event, true)) } finally { event.recycle() }
    }

    private fun canvas(): InkCanvasView {
        var result: InkCanvasView? = null
        compose.waitUntil(5_000) {
            instrumentation.runOnMainSync {
                fun visit(view: View) {
                    if (view is InkCanvasView && view.isShown) result = view
                    else if (view is ViewGroup) repeat(view.childCount) { visit(view.getChildAt(it)) }
                }
                visit(compose.activity.window.decorView)
            }
            result != null
        }
        return requireNotNull(result)
    }
}
