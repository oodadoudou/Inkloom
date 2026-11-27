package app.inkloom

import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** With no wheel shortcut set, the mouse wheel scrolls the canvas and Ctrl+wheel zooms about the pointer. */
@RunWith(AndroidJUnit4::class)
class CanvasMouseWheelTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun wheelPansAndCtrlWheelZooms() {
        val pans = mutableListOf<Pair<Float, Float>>()
        val scales = mutableListOf<Triple<Float, Float, Float>>()
        lateinit var view: InkCanvasView
        instrumentation.runOnMainSync {
            view = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200)
                onViewportPan = { dx, dy -> pans += dx to dy }
                onViewportScale = { f, x, y -> scales += Triple(f, x, y) }
            }
        }
        assertTrue(wheel(view, 1f, 0))
        assertEquals(1, pans.size)
        assertEquals(0f, pans.single().first, 0f)
        assertTrue("wheel up moves the page down", pans.single().second > 0f)
        assertTrue(wheel(view, 1f, KeyEvent.META_SHIFT_ON))
        assertTrue("shift scrolls sideways", pans.last().first > 0f && pans.last().second == 0f)
        assertTrue(wheel(view, 1f, KeyEvent.META_CTRL_ON))
        assertEquals(1, scales.size)
        assertTrue(scales.single().first > 1f)
        assertEquals(120f, scales.single().second, 0f)
        assertEquals(80f, scales.single().third, 0f)
    }

    private fun wheel(view: InkCanvasView, vertical: Float, meta: Int): Boolean {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_MOUSE }
        val coords = MotionEvent.PointerCoords().apply { x = 120f; y = 80f; setAxisValue(MotionEvent.AXIS_VSCROLL, vertical) }
        val event = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_SCROLL, 1, arrayOf(props), arrayOf(coords), meta, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_MOUSE, 0)
        var handled = false
        try { instrumentation.runOnMainSync { handled = view.onGenericMotionEvent(event) } } finally { event.recycle() }
        return handled
    }
}
