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
import app.inkloom.settings.ViewToolKind
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.ViewToolSelection
import app.inkloom.ui.applyBrushConfiguration
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's Move layer tool: a drag moves the editing layer as one undo step, and the arrows nudge it. */
@RunWith(AndroidJUnit4::class)
class MoveLayerToolTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @After fun clearViewTool() = instrumentation.runOnMainSync { ViewToolSelection.clear() }

    @Test fun aDragMovesTheLayerAsOneUndoStepAndAnArrowNudgesIt() {
        val surface = PixelTileSurface(200, 200)
        surface.beginWrite("one dot").use { it.setPixel(50, 50, Color.BLACK); it.commit().close() }
        lateinit var view: InkCanvasView
        instrumentation.runOnMainSync {
            view = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200)
                tool = EditorTool.PEN
                activeLayerId = "ink"; pagePaperColor = Color.WHITE
                pageModelWidth = 200f; pageModelHeight = 200f
                setRasterLayerSurfaces(mapOf("ink" to surface))
                onRasterLayerCommitted = { }
                applyBrushConfiguration(EditorTool.PEN, AppSettings(fingerDrawing = true), null, 8f, 1f, Color.BLACK, EraserPreset.NORMAL_FREE)
            }
            ViewToolSelection.pick(ViewToolKind.MOVE_LAYER)
        }
        send(view, 0L, MotionEvent.ACTION_DOWN, 100f, 100f)
        send(view, 20L, MotionEvent.ACTION_MOVE, 115f, 100f)
        send(view, 40L, MotionEvent.ACTION_MOVE, 130f, 100f)
        send(view, 60L, MotionEvent.ACTION_UP, 130f, 100f)
        instrumentation.waitForIdleSync()
        assertEquals("the pen drew nothing; the dot moved 30 px", Color.BLACK, surface.pixelAt(80, 50))
        assertEquals(0, Color.alpha(surface.pixelAt(50, 50)))
        instrumentation.runOnMainSync { view.undo() }
        assertEquals("one undo puts it back", Color.BLACK, surface.pixelAt(50, 50))
        assertEquals(0, Color.alpha(surface.pixelAt(80, 50)))
        instrumentation.runOnMainSync { view.nudgeLayer(1, 0) }
        assertEquals(Color.BLACK, surface.pixelAt(51, 50))
    }

    private fun send(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float) {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }
        val event = MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { instrumentation.runOnMainSync { view.onTouchEvent(event) } } finally { event.recycle() }
    }
}
