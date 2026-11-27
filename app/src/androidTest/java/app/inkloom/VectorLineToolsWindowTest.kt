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
import app.inkloom.document.VectorLinePick
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.editPickedVectorLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runners.model.Statement
import kotlin.math.abs

/** Vector magnet, Object picking, fills that refer to vector centre lines, and Convert to vector. */
class VectorLineToolsWindowTest {
    private val compose = createAndroidComposeRule<MainActivity>()
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val preferences get() = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("inkloom_settings", Context.MODE_PRIVATE)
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

    @Test fun vectorMagnetPullsANewLineEndOntoAnExistingLine() {
        val view = newNote()
        val layer = addVectorLayer(view)
        // The pen has no bar over the canvas; its pop-up holds the vector magnet, as CSP's Tool property does.
        compose.toggleInBrushPopup("Vector magnet")
        compose.waitUntil(5_000) { preferences.getBoolean("vectorMagnet", false) }
        compose.waitForIdle(); SystemClock.sleep(300)
        val at = pagePoints(view)
        stroke(at(.4f, .2f), at(.4f, .8f))
        awaitLines(layer.id, 1)
        stroke(at(.1f, .5f), at(.39f, .5f))
        awaitLines(layer.id, 2)
        val wall = lines(layer.id).first(); val drawn = lines(layer.id).last()
        val wallX = (0 until wall.pointCount).map { wall.x(it) }.average().toFloat()
        assertEquals("the end lands on the line", wallX, drawn.x(drawn.pointCount - 1), .004f)
        assertEquals("the start stays put", .1f, drawn.x(0), .01f)
        compose.onAllNodesWithContentDescription("Undo").onFirst().performClick()
        awaitLines(layer.id, 1)
    }

    @Test fun objectToolPicksOneLineToEditAndDelete() {
        val view = newNote()
        val layer = addVectorLayer(view)
        val at = pagePoints(view)
        stroke(at(.1f, .3f), at(.4f, .3f))
        stroke(at(.1f, .6f), at(.4f, .6f))
        awaitLines(layer.id, 2)
        val lower = lines(layer.id).first { it.y(0) > .5f }

        compose.onNodeWithContentDescription("Selection").performClick()
        compose.pickSubtool("Object tool")
        compose.waitUntil(5_000) { preferences.getString("selectionShape", null) == "OBJECT" }
        compose.waitForIdle(); SystemClock.sleep(300)
        tap(at(.25f, .6f))
        compose.waitUntil(5_000) { view.pickedVectorLineIds() == setOf(lower.id) }
        compose.onNodeWithContentDescription("Delete lines").assertExists()

        instrumentation.runOnMainSync { assertTrue(view.editPickedVectorLines { content, ids -> VectorLinePick.resized(content, ids, lower.diameter * 3f) }) }
        compose.waitUntil(10_000) { lines(layer.id).first { it.id == lower.id }.diameter > lower.diameter * 2f }
        assertEquals("the other line keeps its width", lower.diameter, lines(layer.id).first { it.id != lower.id }.diameter)

        compose.onNodeWithContentDescription("Delete lines").performClick()
        awaitLines(layer.id, 1)
        assertFalse(lines(layer.id).any { it.id == lower.id })
        compose.onAllNodesWithContentDescription("Undo").onFirst().performClick()
        awaitLines(layer.id, 2)

        tap(at(.25f, .85f))
        compose.waitUntil(5_000) { view.pickedVectorLineIds().isEmpty() }
    }

    @Test fun linesKeepTheirBrushAndAPickedLineTakesTheCurrentBrush() {
        val view = newNote()
        val layer = addVectorLayer(view)
        val at = pagePoints(view)
        stroke(at(.1f, .4f), at(.4f, .4f))
        awaitLines(layer.id, 1)
        var style: app.inkloom.document.VectorPenStyle? = null
        instrumentation.runOnMainSync { style = view.currentVectorPenStyle() }
        val current = style?.brush
        val drawn = lines(layer.id).single()
        assertEquals("the line keeps the brush it was drawn with", current?.presetId, drawn.brush?.presetId)
        assertEquals(current?.snapshot, drawn.brush?.snapshot)
        assertReplayMatches(view)

        // Back to the round pen, then the Object tool gives the picked line the current brush again.
        if (drawn.brush != null) {
            instrumentation.runOnMainSync { assertTrue(view.editVectorLayer { content, _ -> content.copy(strokes = content.strokes.map { it.copy(brush = null) }) }) }
            compose.waitUntil(10_000) { lines(layer.id).single().brush == null }
            assertReplayMatches(view)
        }
        compose.onNodeWithContentDescription("Selection").performClick()
        compose.pickSubtool("Object tool")
        compose.waitUntil(5_000) { preferences.getString("selectionShape", null) == "OBJECT" }
        compose.waitForIdle(); SystemClock.sleep(300)
        tap(at(.25f, .4f))
        compose.waitUntil(5_000) { view.pickedVectorLineIds() == setOf(drawn.id) }
        compose.onNodeWithContentDescription("Use current brush").performClick()
        compose.waitUntil(10_000) { lines(layer.id).single().brush?.presetId == current?.presetId }
        current?.let { assertEquals("a line given a brush gets its own seed", app.inkloom.document.VectorStrokeBrush.seedFor(drawn.id), lines(layer.id).single().brush?.seed) }
        assertReplayMatches(view)

        // Editing the width re-renders the line with its brush.
        instrumentation.runOnMainSync { assertTrue(view.editPickedVectorLines { content, ids -> VectorLinePick.resized(content, ids, drawn.diameter * 2f) }) }
        compose.waitUntil(10_000) { lines(layer.id).single().diameter > drawn.diameter * 1.5f }
        assertReplayMatches(view)
        compose.onAllNodesWithContentDescription("Undo").onFirst().performClick()
        compose.waitUntil(10_000) { lines(layer.id).single().diameter < drawn.diameter * 1.5f }
        assertReplayMatches(view)
    }

    /** The live pixels are exactly the lines rendered afresh, up to rounding. */
    private fun assertReplayMatches(view: InkCanvasView) {
        compose.waitUntil(10_000) { !view.hasPendingPaintPublicationForMerge() }
        var live: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot? = null
        var replay: app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot? = null
        instrumentation.runOnMainSync { view.awaitV5StrokeWorkerIdleForTest(); live = view.activeRasterSnapshotForTest(); replay = view.vectorReplayForTest() }
        val a = requireNotNull(live); val b = requireNotNull(replay)
        var worst = 0; var inked = 0
        for (y in 0 until a.logicalHeight step 2) for (x in 0 until a.logicalWidth step 2) {
            val p = a.pixelAt(x, y); val q = b.pixelAt(x, y)
            if (p != 0) inked++
            for (shift in intArrayOf(0, 8, 16, 24)) worst = maxOf(worst, abs((p ushr shift and 255) - (q ushr shift and 255)))
        }
        assertTrue("the layer has ink", inked > 0)
        assertTrue("live pixels match the replayed lines (worst channel difference $worst)", worst <= 2)
    }

    @Test fun bucketFillReachesUnderTheInkWhenReferringToCentreLines() {
        val view = newNote()
        val rasterName = model().currentPage()!!.layers.first { it.id == view.activeLayerId }.name
        val layer = addVectorLayer(view)
        compose.setBrushSize(24f)
        compose.waitForIdle(); SystemClock.sleep(200)
        val at = pagePoints(view)
        stroke(at(.1f, .3f), at(.45f, .3f)); stroke(at(.45f, .3f), at(.45f, .7f))
        stroke(at(.45f, .7f), at(.1f, .7f)); stroke(at(.1f, .7f), at(.1f, .3f))
        awaitLines(layer.id, 4)
        val right = lines(layer.id)[1]
        val rightX = (0 until right.pointCount).map { right.x(it) }.average().toFloat()

        compose.onAllNodesWithText(rasterName).onFirst().performClick()
        compose.waitUntil(5_000) { view.activeLayerId != layer.id }
        showToolProperties()
        compose.onNodeWithContentDescription("Paint bucket").performClick()
        compose.onNodeWithTag(app.inkloom.ui.ToolSettingsMoreTag).performScrollTo().performClick()
        compose.onNodeWithText("Vector center line").performScrollTo().performClick()
        compose.waitUntil(5_000) { preferences.getBoolean("fillVectorCenterLines", false) }
        // The Tool property panel floats over the page: close it so the tap reaches the canvas.
        compose.onNodeWithContentDescription("Close tool property panel").performClick()
        compose.waitForIdle(); SystemClock.sleep(300)
        tap(at(.28f, .5f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        view.awaitV5StrokeWorkerIdleForTest(); SystemClock.sleep(300)
        val snapshot = requireNotNull(view.activeRasterSnapshotForTest())
        fun alpha(x: Float, y: Float) = snapshot.pixelAt((x * snapshot.logicalWidth).toInt(), (y * snapshot.logicalHeight).toInt()) ushr 24
        val halfWidth = right.diameter * snapshot.logicalWidth / model().currentPage()!!.width / 2f
        assertTrue("the inside is filled", alpha(.28f, .5f) > 0)
        assertTrue("the fill reaches under the ink, past its edge", alpha(rightX - halfWidth * .5f / snapshot.logicalWidth, .5f) > 0)
        assertEquals("the outside is not filled", 0, alpha(.04f, .5f))
    }

    @Test fun convertToVectorTracesTheLayerAndHidesIt() {
        val view = newNote()
        val at = pagePoints(view)
        stroke(at(.1f, .4f), at(.45f, .4f))
        stroke(at(.3f, .2f), at(.3f, .6f))
        compose.waitUntil(10_000) { (view.activeRasterSnapshotForTest()?.tileCount ?: 0) > 0 }
        compose.waitUntil(10_000) { !view.hasPendingPaintPublicationForMerge() }
        val source = model().currentPage()!!.layers.first { it.id == view.activeLayerId }
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.onAllNodesWithContentDescription("Layer actions")[layerRow(source.name)].performClick()
        compose.onNodeWithText("Convert to vector layer").performScrollTo().performClick()
        compose.waitUntil(20_000) { model().currentPage()?.layers?.any { it.vector?.strokes?.isNotEmpty() == true } == true }
        compose.waitUntil(5_000) { model().currentPage()?.layers?.first { it.id == source.id }?.visible == false }
        val traced = model().currentPage()!!.layers.first { it.vector != null }.vector!!.strokes
        assertTrue("the horizontal stroke is traced", traced.any { line ->
            val xs = (0 until line.pointCount).map { line.x(it) }
            (0 until line.pointCount).all { abs(line.y(it) - .4f) < .02f } && xs.max() - xs.min() > .05f
        })
        assertTrue("the vertical stroke is traced", traced.any { line ->
            val ys = (0 until line.pointCount).map { line.y(it) }
            (0 until line.pointCount).all { abs(line.x(it) - .3f) < .02f } && ys.max() - ys.min() > .1f
        })
    }

    private fun newNote(): InkCanvasView {
        compose.onNodeWithText("New Note").performClick()
        compose.onNodeWithText("Create").performClick()
        return canvas()
    }

    private fun showToolProperties() {
        compose.onNodeWithContentDescription("Actions").performClick()
        compose.onNodeWithContentDescription("Actions Views").performClick()
        compose.onNodeWithText("Views…").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Show Tool property view").performClick()
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
    }

    private fun addVectorLayer(view: InkCanvasView): app.inkloom.document.InkLayer {
        compose.onNodeWithContentDescription("Layers").performClick()
        compose.onNodeWithContentDescription("Add vector, fill, gradient or tone layer").performClick()
        compose.onNodeWithText("Vector layer").performClick()
        compose.waitUntil(10_000) { model().currentPage()?.layers?.any { it.vector != null } == true }
        val layer = model().currentPage()!!.layers.first { it.vector != null }
        compose.waitUntil(5_000) { view.activeLayerId == layer.id }
        compose.waitForIdle(); SystemClock.sleep(300)
        return layer
    }

    private fun lines(layerId: String) = model().currentPage()?.layers?.first { it.id == layerId }?.vector?.strokes.orEmpty()

    private fun awaitLines(layerId: String, count: Int) {
        try { compose.waitUntil(10_000) { lines(layerId).size == count } }
        catch (failure: Throwable) { throw AssertionError("expected $count lines, found ${lines(layerId).size}", failure) }
        compose.waitForIdle()
    }

    private fun layerRow(name: String): Int {
        val rows = compose.onAllNodesWithContentDescription("Layer actions").fetchSemanticsNodes()
        val target = compose.onAllNodesWithText(name).fetchSemanticsNodes().first().boundsInRoot.center.y
        return rows.indices.minBy { abs(rows[it].boundsInRoot.center.y - target) }
    }

    private fun model() = androidx.lifecycle.ViewModelProvider(compose.activity)[app.inkloom.ui.InkloomViewModel::class.java]

    /** Screen points for fractions of the page view. */
    private fun pagePoints(view: InkCanvasView): (Float, Float) -> Offset {
        val location = IntArray(2)
        instrumentation.runOnMainSync { view.getLocationOnScreen(location) }
        return { x, y -> Offset(location[0] + view.width * x, location[1] + view.height * y) }
    }

    private fun stroke(start: Offset, end: Offset) {
        val down = SystemClock.uptimeMillis()
        motion(MotionEvent.ACTION_DOWN, start, down)
        for (i in 1..20) { SystemClock.sleep(10); motion(MotionEvent.ACTION_MOVE, start + (end - start) * (i / 20f), down) }
        motion(MotionEvent.ACTION_UP, end, down)
        compose.waitForIdle()
    }

    private fun tap(point: Offset) {
        val down = SystemClock.uptimeMillis()
        motion(MotionEvent.ACTION_DOWN, point, down)
        SystemClock.sleep(30)
        motion(MotionEvent.ACTION_UP, point, down)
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
