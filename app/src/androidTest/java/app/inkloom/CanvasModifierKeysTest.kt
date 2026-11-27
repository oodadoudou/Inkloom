package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's modifier keys on the pen: Shift+tap draws a straight line from the last stroke, Alt+tap picks a colour. */
@RunWith(AndroidJUnit4::class)
class CanvasModifierKeysTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun shiftTapDrawsAStraightLineFromTheLastStrokeAsOneUndoStep() {
        val surface = PixelTileSurface(200, 200)
        val view = canvas(surface)
        stroke(view, 0L, 30f to 30f, 40f to 30f)
        settle(view)
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_SHIFT_LEFT)
        tap(view, 1_000L, 160f, 160f, KeyEvent.META_SHIFT_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_SHIFT_LEFT)
        settle(view)
        assertTrue("the line runs from the stroke's end", inked(surface, 100, 95))
        assertTrue("to the tap", inked(surface, 155, 155))
        instrumentation.runOnMainSync { view.undo() }
        settle(view)
        assertFalse("one undo removes the line", inked(surface, 100, 95))
        assertTrue("the first stroke stays", inked(surface, 35, 30))
    }

    @Test fun withoutShiftATapIsAnOrdinaryDot() {
        val surface = PixelTileSurface(200, 200)
        val view = canvas(surface)
        stroke(view, 0L, 30f to 30f, 40f to 30f)
        tap(view, 1_000L, 160f, 160f, 0)
        settle(view)
        assertFalse(inked(surface, 100, 95))
    }

    @Test fun altTapPicksTheColourInsteadOfDrawing() {
        val surface = PixelTileSurface(200, 200)
        val sampled = mutableListOf<Int>()
        val view = canvas(surface) { onColorSampled = { sampled += it } }
        key(view, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT)
        tap(view, 0L, 100f, 100f, KeyEvent.META_ALT_ON)
        key(view, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT)
        settle(view)
        assertTrue("a colour was picked", sampled.isNotEmpty())
        assertEquals("nothing was drawn", 0, Color.alpha(surface.pixelAt(100, 100)))
    }

    private fun inked(surface: PixelTileSurface, x: Int, y: Int) =
        (-4..4).any { dy -> (-4..4).any { dx -> Color.alpha(surface.pixelAt(x + dx, y + dy)) > 0 } }

    private fun settle(view: InkCanvasView) {
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.waitForIdleSync()
    }

    private fun canvas(surface: PixelTileSurface, block: InkCanvasView.() -> Unit = {}): InkCanvasView {
        lateinit var result: InkCanvasView
        instrumentation.runOnMainSync {
            result = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200)
                tool = EditorTool.PEN
                activeLayerId = "ink"; pagePaperColor = Color.WHITE
                setRasterLayerSurfaces(mapOf("ink" to surface))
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

    private fun stroke(view: InkCanvasView, time: Long, from: Pair<Float, Float>, to: Pair<Float, Float>) {
        send(view, time, MotionEvent.ACTION_DOWN, from.first, from.second, 0)
        send(view, time + 20L, MotionEvent.ACTION_MOVE, (from.first + to.first) / 2f, (from.second + to.second) / 2f, 0)
        send(view, time + 40L, MotionEvent.ACTION_MOVE, to.first, to.second, 0)
        send(view, time + 60L, MotionEvent.ACTION_UP, to.first, to.second, 0)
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
