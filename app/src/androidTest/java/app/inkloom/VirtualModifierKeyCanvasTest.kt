package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.settings.ModifierKeyAssignment
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutActivation
import app.inkloom.settings.ShortcutPhase
import app.inkloom.ui.ExcludedPointerFilter
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.VirtualModifierKey
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's tablet modifier key on the canvas: it drives the same Shift, Alt and Space behaviours as a keyboard. */
@RunWith(AndroidJUnit4::class)
class VirtualModifierKeyCanvasTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun aTappedShiftDrawsOneStraightLineThenLetsGo() {
        val surface = PixelTileSurface(200, 200)
        val key = VirtualModifierKey()
        val view = canvas(surface) { virtualModifierKey = key }
        stroke(view, 0L, 30f to 30f, 40f to 30f)
        settle(view)
        instrumentation.runOnMainSync { key.press(); key.release(tap = true) }
        tap(view, 1_000L, 160f, 160f)
        settle(view)
        assertTrue("the line runs from the stroke's end", inked(surface, 100, 95))
        assertFalse("the latch lasted one contact", key.state.active)
        tap(view, 2_000L, 40f, 160f)
        settle(view)
        assertFalse("the next tap is a dot", inked(surface, 100, 160))
    }

    @Test fun aHeldAltPicksTheColourAndStaysHeld() {
        val surface = PixelTileSurface(200, 200)
        val sampled = mutableListOf<Int>()
        val key = VirtualModifierKey().apply { assignment = ModifierKeyAssignment.ALT }
        val view = canvas(surface) { virtualModifierKey = key; onColorSampled = { sampled += it } }
        instrumentation.runOnMainSync { key.press() }
        tap(view, 0L, 100f, 100f)
        settle(view)
        assertTrue("a colour was picked", sampled.isNotEmpty())
        assertEquals("nothing was drawn", 0, Color.alpha(surface.pixelAt(100, 100)))
        assertTrue(key.state.held)
        instrumentation.runOnMainSync { key.release(tap = true) }
        assertFalse("a used hold does not latch", key.state.active)
    }

    @Test fun aSpaceKeyHoldsTheHandToolThroughTheShortcutBindings() {
        val activations = mutableListOf<ShortcutActivation>()
        val key = VirtualModifierKey().apply { assignment = ModifierKeyAssignment.SPACE }
        val view = canvas(PixelTileSurface(200, 200)) { onShortcutAction = { activations += it } }
        key.onSpace = { pressed -> view.pressVirtualSpace(pressed) }
        instrumentation.runOnMainSync { key.press(); key.cancelHold() }
        assertEquals(listOf(ShortcutAction.HAND_TOOL to ShortcutPhase.PRESS, ShortcutAction.HAND_TOOL to ShortcutPhase.RELEASE),
            activations.map { it.action to it.phase })
    }

    @Test fun theFingerOnTheKeyNeverDrawsWhileThePenStrokes() {
        val surface = PixelTileSurface(200, 200)
        val view = canvas(surface)
        val filter = ExcludedPointerFilter()
        val onKey = { x: Float, y: Float -> x < 40f && y < 40f }
        fun send(time: Long, action: Int, pointers: List<Pointer>) {
            val event = event(time, action, pointers)
            try { instrumentation.runOnMainSync { filter.filter(event, onKey, dropped = true) { view.onTouchEvent(it) } } } finally { event.recycle() }
        }
        val finger = Pointer(0, MotionEvent.TOOL_TYPE_FINGER, 15f, 15f)
        send(0L, MotionEvent.ACTION_DOWN, listOf(finger))
        send(20L, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(finger, pen(80f)))
        (1..6).forEach { step -> send(20L + step * 16L, MotionEvent.ACTION_MOVE, listOf(finger.copy(x = 15f + step), pen(80f + step * 10f))) }
        send(140L, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), listOf(finger, pen(140f)))
        send(160L, MotionEvent.ACTION_UP, listOf(finger))
        settle(view)
        assertTrue("the pen drew", inked(surface, 110, 100))
        assertFalse("the finger on the key did not", inked(surface, 15, 15))
    }

    @Test fun rewrittenPacketsKeepRawCoordinatesAndHistory() {
        val filter = ExcludedPointerFilter()
        val down = event(0L, MotionEvent.ACTION_DOWN, listOf(Pointer(0, MotionEvent.TOOL_TYPE_FINGER, 5f, 5f)))
        val move = event(16L, MotionEvent.ACTION_MOVE, listOf(Pointer(0, MotionEvent.TOOL_TYPE_FINGER, 5f, 5f), pen(50f))).apply {
            addBatch(24L, arrayOf(coords(5f, 5f), coords(60f, 100f)), 0)
            offsetLocation(-7f, -3f)
        }
        try {
            filter.filter(down, { x, _ -> x < 10f }, dropped = Unit) { error("the key's own contact reached the canvas") }
            var seen = false
            filter.filter(move, { x, _ -> x < 10f }, dropped = Unit) { out ->
                seen = true
                assertEquals(1, out.pointerCount)
                assertEquals(1, out.getPointerId(0))
                assertEquals(MotionEvent.TOOL_TYPE_STYLUS, out.getToolType(0))
                assertEquals(53f, out.x, .01f)
                assertEquals(60f, out.rawX, .01f)
                assertEquals(1, out.historySize)
                assertEquals(43f, out.getHistoricalX(0, 0), .01f)
                assertEquals(24L, out.eventTime)
            }
            assertTrue(seen)
        } finally {
            down.recycle(); move.recycle()
        }
    }

    private data class Pointer(val id: Int, val tool: Int, val x: Float, val y: Float)

    private fun pen(x: Float) = Pointer(1, MotionEvent.TOOL_TYPE_STYLUS, x, 100f)

    private fun coords(x: Float, y: Float) = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }

    private fun event(time: Long, action: Int, pointers: List<Pointer>): MotionEvent {
        val props = pointers.map { p -> MotionEvent.PointerProperties().apply { id = p.id; toolType = p.tool } }.toTypedArray()
        val coords = pointers.map { coords(it.x, it.y) }.toTypedArray()
        return MotionEvent.obtain(0L, time, action, pointers.size, props, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN or InputDevice.SOURCE_STYLUS, 0)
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

    private fun stroke(view: InkCanvasView, time: Long, from: Pair<Float, Float>, to: Pair<Float, Float>) {
        send(view, time, MotionEvent.ACTION_DOWN, from.first, from.second)
        send(view, time + 20L, MotionEvent.ACTION_MOVE, (from.first + to.first) / 2f, (from.second + to.second) / 2f)
        send(view, time + 40L, MotionEvent.ACTION_MOVE, to.first, to.second)
        send(view, time + 60L, MotionEvent.ACTION_UP, to.first, to.second)
    }

    private fun tap(view: InkCanvasView, time: Long, x: Float, y: Float) {
        send(view, time, MotionEvent.ACTION_DOWN, x, y)
        send(view, time + 30L, MotionEvent.ACTION_UP, x, y)
    }

    private fun send(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float) {
        val event = event(time, action, listOf(Pointer(0, MotionEvent.TOOL_TYPE_FINGER, x, y)))
        try { instrumentation.runOnMainSync { view.onTouchEvent(event) } } finally { event.recycle() }
    }
}
