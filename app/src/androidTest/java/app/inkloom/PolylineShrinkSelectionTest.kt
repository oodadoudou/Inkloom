package app.inkloom

import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.model.EditorTool
import app.inkloom.settings.SelectionShape
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Polyline taps build a straight-edged selection; Shrink selection finds nothing on an empty page. */
@RunWith(AndroidJUnit4::class)
class PolylineShrinkSelectionTest {
    private fun view(shape: SelectionShape, onMask: (MaskTileSurfaceSnapshot) -> Unit = {}) =
        InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
            layout(0, 0, 400, 400)
            pageModelWidth = 400f
            pageModelHeight = 400f
            tool = EditorTool.SELECT
            selectionShape = shape
            onSparseFillCommitted = { mask, _, _, _ -> onMask(mask) }
        }

    @Test fun tappingTheFirstCornerClosesThePolyline() {
        var mask: MaskTileSurfaceSnapshot? = null
        val view = view(SelectionShape.POLYLINE) { mask = it }
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            tap(view, 100f, 100f, 0L)
            tap(view, 300f, 100f, 1_000L)
            tap(view, 300f, 300f, 2_000L)
            assertFalse("Three corners are not a selection until closed", view.fillSelection())
            tap(view, 101f, 101f, 3_000L)
            assertTrue(view.fillSelection())
        }
        val selected = requireNotNull(mask)
        // The triangle (100,100)-(300,100)-(300,300): its upper right is in, its lower left out.
        assertTrue(selected.alphaAt(selected.logicalWidth * 5 / 8, selected.logicalHeight * 3 / 8) > 0)
        assertEquals(0, selected.alphaAt(selected.logicalWidth * 3 / 8, selected.logicalHeight * 5 / 8))
    }

    @Test fun doubleTapClosesThePolyline() {
        val view = view(SelectionShape.POLYLINE)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            tap(view, 100f, 100f, 0L)
            tap(view, 300f, 100f, 1_000L)
            tap(view, 300f, 300f, 2_000L)
            tap(view, 300f, 300f, 2_150L)
            assertTrue(view.fillSelection())
        }
    }

    @Test fun shrinkOnAnEmptyPageSelectsNothing() {
        val view = view(SelectionShape.SHRINK)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            stylus(view, MotionEvent.ACTION_DOWN, 50f, 50f, 0L)
            stylus(view, MotionEvent.ACTION_MOVE, 350f, 50f, 10L)
            stylus(view, MotionEvent.ACTION_MOVE, 350f, 350f, 20L)
            stylus(view, MotionEvent.ACTION_MOVE, 50f, 350f, 30L)
            stylus(view, MotionEvent.ACTION_UP, 50f, 60f, 40L)
            assertFalse(view.fillSelection())
        }
    }

    private fun tap(view: InkCanvasView, x: Float, y: Float, at: Long) {
        stylus(view, MotionEvent.ACTION_DOWN, x, y, at)
        stylus(view, MotionEvent.ACTION_UP, x, y, at + 20)
    }

    private fun stylus(view: InkCanvasView, action: Int, x: Float, y: Float, eventTime: Long) {
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coordinates = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .05f; touchMajor = 8f })
        MotionEvent.obtain(0L, eventTime, action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
    }
}
