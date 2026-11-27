package app.inkloom

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.model.EditorTool
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The held Zoom tool drags the zoom about the contact; the Rotate tool with Shift turns in 15° steps. */
@RunWith(AndroidJUnit4::class)
class CanvasViewToolDragTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun zoomToolDragRightZoomsInAboutTheContact() {
        val scales = mutableListOf<Triple<Float, Float, Float>>()
        val view = canvas { zoomNavigation = true; onViewportScale = { f, x, y -> scales += Triple(f, x, y) } }
        drag(view, 60f to 80f, 160f to 80f, 0)
        assertTrue("zoomed in", scales.fold(1f) { total, (f, _, _) -> total * f } > 1.5f)
        assertTrue("about the contact", scales.all { (_, x, y) -> x == 60f && y == 80f })
        scales.clear()
        drag(view, 160f to 80f, 60f to 80f, 0)
        assertTrue("left zooms out", scales.fold(1f) { total, (f, _, _) -> total * f } < .7f)
    }

    @Test fun rotateToolWithShiftTurnsInWholeSteps() {
        val turns = mutableListOf<Float>()
        lateinit var view: InkCanvasView
        view = canvas {
            rotateNavigation = true
            onViewportRotate = { turns += it; view.viewportRotationDegrees += it }
        }
        drag(view, 20f to 80f, 180f to 80f, KeyEvent.META_SHIFT_ON)
        assertTrue(turns.isNotEmpty())
        assertEquals("lands on a step", 0f, view.viewportRotationDegrees % 15f, 1e-3f)
        assertTrue(turns.all { kotlin.math.abs(it % 15f) < 1e-3f })
    }

    private fun canvas(block: InkCanvasView.() -> Unit): InkCanvasView {
        lateinit var result: InkCanvasView
        instrumentation.runOnMainSync {
            result = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200)
                tool = EditorTool.PEN
                forceNavigation = true
                block()
            }
        }
        return result
    }

    private fun drag(view: InkCanvasView, from: Pair<Float, Float>, to: Pair<Float, Float>, meta: Int) {
        send(view, 0L, MotionEvent.ACTION_DOWN, from.first, from.second, meta)
        (1..10).forEach { i ->
            val t = i / 10f
            send(view, i * 16L, MotionEvent.ACTION_MOVE, from.first + (to.first - from.first) * t, from.second + (to.second - from.second) * t, meta)
        }
        send(view, 200L, MotionEvent.ACTION_UP, to.first, to.second, meta)
    }

    private fun send(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float, meta: Int) {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }
        val event = MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), meta, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { instrumentation.runOnMainSync { view.onTouchEvent(event) } } finally { event.recycle() }
    }
}
