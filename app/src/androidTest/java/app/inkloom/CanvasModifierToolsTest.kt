package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.selection.DocumentSelectionRuntime
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.settings.SelectionShape
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's default modifier keys beyond Alt and Shift on the pen: Ctrl is the Object tool, Ctrl+Shift picks layers, Shift adds to a selection. */
@RunWith(AndroidJUnit4::class)
class CanvasModifierToolsTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun ctrlDragOnALayersContentMovesItAsOneUndoStepAndThePenStays() {
        val surface = block(40)
        val view = canvas(mapOf("ink" to surface))
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT)
        drag(view, 0L, 45f to 45f, 145f to 45f, KeyEvent.META_CTRL_ON, KeyEvent.META_CTRL_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT)
        settle(view)
        assertEquals("the block left its place", 0, alpha(surface, 45, 45))
        assertTrue("and arrived 100 px to the right", alpha(surface, 145, 45) > 0)
        instrumentation.runOnMainSync { assertEquals(EditorTool.PEN, view.tool) }
        tap(view, 1_000L, 20f, 180f, 0)
        settle(view)
        assertTrue("the pen draws again", inked(surface, 20, 180))
        instrumentation.runOnMainSync { view.undo() }
        settle(view)
        assertTrue("the first undo takes the dot only", alpha(surface, 145, 45) > 0)
        instrumentation.runOnMainSync { view.undo() }
        settle(view)
        assertTrue("the second puts the block back", alpha(surface, 45, 45) > 0)
        assertEquals(0, alpha(surface, 145, 45))
    }

    @Test fun lettingCtrlGoMidDragFinishesTheMoveAndACtrlTapMovesNothing() {
        val surface = block(40)
        val view = canvas(mapOf("ink" to surface))
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT)
        val untouched = surface.revision
        tap(view, 0L, 100f, 100f, KeyEvent.META_CTRL_ON)
        settle(view)
        assertEquals("a tap is not a move", untouched, surface.revision)
        drag(view, 500L, 100f to 100f, 180f to 100f, KeyEvent.META_CTRL_ON, KeyEvent.META_CTRL_ON)
        settle(view)
        assertEquals("a drag that starts where nothing is drawn moves nothing", untouched, surface.revision)
        send(view, 1_000L, MotionEvent.ACTION_DOWN, 45f, 45f, KeyEvent.META_CTRL_ON)
        send(view, 1_020L, MotionEvent.ACTION_MOVE, 95f, 45f, KeyEvent.META_CTRL_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT)
        send(view, 1_040L, MotionEvent.ACTION_MOVE, 145f, 45f, 0)
        send(view, 1_060L, MotionEvent.ACTION_UP, 145f, 45f, 0)
        settle(view)
        assertEquals(0, alpha(surface, 45, 45))
        assertTrue("the move ran to the pen-up", alpha(surface, 145, 45) > 0)
        tap(view, 2_000L, 20f, 180f, 0)
        settle(view)
        assertTrue("the next contact draws", inked(surface, 20, 180))
        assertTrue("and moves nothing", alpha(surface, 145, 45) > 0)
    }

    @Test fun ctrlDragOnAnotherLayersContentMakesItTheEditingLayerAndMovesIt() {
        val lower = block(40)
        val upper = block(140)
        val picked = mutableListOf<List<String>>()
        val view = canvas(mapOf("lower" to lower, "upper" to upper)) {
            activeLayerId = "upper"
            onLayerPickCandidates = { picked += it }
        }
        val untouched = upper.revision
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT)
        drag(view, 0L, 45f to 45f, 45f to 145f, KeyEvent.META_CTRL_ON, KeyEvent.META_CTRL_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CTRL_LEFT)
        settle(view)
        assertEquals("the layer under the pen became the editing layer", listOf(listOf("lower")), picked)
        instrumentation.runOnMainSync { assertEquals("lower", view.activeLayerId) }
        assertEquals(0, alpha(lower, 45, 45))
        assertTrue("and moved 100 px down", alpha(lower, 45, 145) > 0)
        assertEquals("the layer that was being edited is untouched", untouched, upper.revision)
    }

    @Test fun ctrlShiftDragSelectsEveryLayerWithContentInTheArea() {
        val lower = block(40)
        val upper = block(140)
        val picked = mutableListOf<List<String>>()
        val view = canvas(mapOf("lower" to lower, "upper" to upper)) { onLayersPicked = { picked += it } }
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT)
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        drag(view, 0L, 20f to 20f, 180f to 180f, meta, meta)
        drag(view, 1_000L, 120f to 120f, 180f to 180f, meta, meta)
        drag(view, 2_000L, 60f to 60f, 120f to 120f, meta, meta)
        settle(view)
        assertEquals("both layers, topmost first; then the one layer in the smaller area; nothing for an empty area",
            listOf(listOf("upper", "lower"), listOf("upper")), picked)
    }

    @Test fun ctrlShiftTapPicksTheTopLayerWithContentUnderThePointer() {
        val lower = block(40)
        val upper = block(140)
        val picked = mutableListOf<List<String>>()
        val view = canvas(mapOf("lower" to lower, "upper" to upper)) {
            layerOrder = listOf("lower", "upper")
            activeLayerId = "upper"
            onLayerPickCandidates = { picked += it }
        }
        val before = lower.revision to upper.revision
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CTRL_LEFT)
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)
        val meta = KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
        tap(view, 0L, 45f, 45f, meta)
        tap(view, 1_000L, 100f, 100f, meta)
        settle(view)
        assertEquals("only the tap on content picks, and it picks that layer", listOf(listOf("lower")), picked)
        assertEquals("nothing was drawn or moved", before, lower.revision to upper.revision)
    }

    @Test fun shiftTapWithTheEraserErasesAStraightLine() {
        val surface = PixelTileSurface(200, 200).also { pixels ->
            pixels.beginWrite("filled").use { write ->
                for (y in 0 until 200) for (x in 0 until 200) write.setPixel(x, y, Color.RED)
                write.commit().close()
            }
        }
        val view = canvas(mapOf("ink" to surface)) {
            tool = EditorTool.ERASER
            applyBrushConfiguration(EditorTool.ERASER, AppSettings(fingerDrawing = true), null, 8f, 1f, Color.BLACK, EraserPreset.NORMAL_FREE)
        }
        drag(view, 0L, 30f to 30f, 40f to 30f, 0, 0)
        settle(view)
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)
        tap(view, 1_000L, 160f, 160f, KeyEvent.META_SHIFT_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        settle(view)
        assertTrue("erased along the line from the last stroke to the tap", (-4..4).any { alpha(surface, 100 + it, 95) < 255 })
        assertEquals("and nowhere else", 255, alpha(surface, 100, 30))
    }

    @Test fun shiftAddsARectangleToTheSelectionAndAltTakesOneAway() {
        val surface = PixelTileSurface(200, 200)
        val view = canvas(mapOf("ink" to surface)) {
            pageModelWidth = 200f; pageModelHeight = 200f
            bindDocumentSelectionState(DocumentSelectionRuntime().stateFor("document", "page", 200, 200))
            tool = EditorTool.SELECT
            selectionShape = SelectionShape.RECTANGLE
        }
        fun selected(x: Int, y: Int): Boolean {
            var alpha = 0
            instrumentation.runOnMainSync { alpha = view.selectionMaskSurfaceSnapshot()?.alphaAt(x, y) ?: 0 }
            return alpha > 0
        }
        drag(view, 0L, 20f to 20f, 80f to 80f, 0, 0)
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)
        drag(view, 1_000L, 120f to 120f, 180f to 180f, KeyEvent.META_SHIFT_ON, KeyEvent.META_SHIFT_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        assertTrue("the first rectangle stays", selected(50, 50))
        assertTrue("the second joined it", selected(150, 150))
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT)
        drag(view, 2_000L, 10f to 10f, 90f to 90f, KeyEvent.META_ALT_ON, KeyEvent.META_ALT_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT)
        assertFalse("Alt took the first away", selected(50, 50))
        assertTrue(selected(150, 150))
        drag(view, 3_000L, 20f to 120f, 80f to 180f, 0, 0)
        assertFalse("without a key a new rectangle replaces the selection", selected(150, 150))
        assertTrue(selected(50, 150))
    }

    /** A 10 px opaque square whose corner is at ([at], [at]). */
    private fun block(at: Int) = PixelTileSurface(200, 200).also { pixels ->
        pixels.beginWrite("block").use { write ->
            for (y in at until at + 10) for (x in at until at + 10) write.setPixel(x, y, Color.RED)
            write.commit().close()
        }
    }

    private fun alpha(surface: PixelTileSurface, x: Int, y: Int) = Color.alpha(surface.pixelAt(x, y))

    private fun inked(surface: PixelTileSurface, x: Int, y: Int) =
        (-4..4).any { dy -> (-4..4).any { dx -> alpha(surface, x + dx, y + dy) > 0 } }

    private fun settle(view: InkCanvasView) {
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.waitForIdleSync()
    }

    private fun canvas(surfaces: Map<String, PixelTileSurface>, block: InkCanvasView.() -> Unit = {}): InkCanvasView {
        lateinit var result: InkCanvasView
        instrumentation.runOnMainSync {
            result = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200)
                tool = EditorTool.PEN
                activeLayerId = surfaces.keys.first(); pagePaperColor = Color.WHITE
                layerOrder = surfaces.keys.toList()
                setRasterLayerSurfaces(surfaces)
                onRasterLayerCommitted = { }
                applyBrushConfiguration(EditorTool.PEN, AppSettings(fingerDrawing = true), null, 8f, 1f, Color.BLACK, EraserPreset.NORMAL_FREE)
                block()
            }
        }
        return result
    }

    private fun key(view: InkCanvasView, action: Int, code: Int) = instrumentation.runOnMainSync {
        val event = KeyEvent(0L, 0L, action, code, 0)
        if (action == KeyEvent.ACTION_DOWN) view.onKeyDown(code, event) else view.onKeyUp(code, event)
    }

    private fun drag(view: InkCanvasView, time: Long, from: Pair<Float, Float>, to: Pair<Float, Float>, meta: Int, endMeta: Int) {
        send(view, time, MotionEvent.ACTION_DOWN, from.first, from.second, meta)
        send(view, time + 20L, MotionEvent.ACTION_MOVE, (from.first + to.first) / 2f, (from.second + to.second) / 2f, meta)
        send(view, time + 40L, MotionEvent.ACTION_MOVE, to.first, to.second, endMeta)
        send(view, time + 60L, MotionEvent.ACTION_UP, to.first, to.second, endMeta)
    }

    private fun tap(view: InkCanvasView, time: Long, x: Float, y: Float, meta: Int) {
        send(view, time, MotionEvent.ACTION_DOWN, x, y, meta)
        send(view, time + 30L, MotionEvent.ACTION_UP, x, y, meta)
    }

    private fun send(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float, meta: Int) {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }
        val event = MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), meta, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { instrumentation.runOnMainSync { view.onTouchEvent(event) } } finally { event.recycle() }
    }
}
