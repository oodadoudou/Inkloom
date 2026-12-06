package app.inkloom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.BrushAntiAlias
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The brush's Anti-aliasing reaches the stroke on the real canvas. */
@RunWith(AndroidJUnit4::class)
class BrushAntiAliasCanvasTest {
    @Test fun antiAliasingNoneDrawsOnlyFullOrEmptyPixelsAndMiddleDrawsSoftOnes() {
        fun draw(mode: Int): IntArray {
            val surface = PixelTileSurface(300, 200)
            lateinit var view: InkCanvasView
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                view = InkCanvasView(InstrumentationRegistry.getInstrumentation().targetContext).apply {
                    layout(0, 0, 300, 200)
                    activeLayerId = "paint"
                    setRasterLayerSurfaces(mapOf("paint" to surface))
                    installV5TestInk(size = 40f, color = Color.BLACK)
                    tool = EditorTool.PEN
                    brushAntiAliasMode = mode
                }
                view.stylus(MotionEvent.ACTION_DOWN, 30f, 40f, 10L)
                for (step in 1..8) view.stylus(MotionEvent.ACTION_MOVE, 30f + step * 30f, 40f + step * 15f, 10L + step * 8L)
                view.stylus(MotionEvent.ACTION_UP, 270f, 160f, 90L)
            }
            view.awaitV5StrokeWorkerIdleForTest()
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val frame = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888)
                try { view.draw(Canvas(frame)) } finally { frame.recycle() }
            }
            return surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, 300, 200))
        }
        val none = draw(BrushAntiAlias.NONE).map { it ushr 24 }
        assertTrue(none.any { it == 255 })
        assertTrue("None leaves no half-covered edge pixels", none.all { it == 0 || it == 255 })
        assertTrue("Middle softens the edge", draw(BrushAntiAlias.MEDIUM).any { (it ushr 24) in 1..254 })
    }

    private fun InkCanvasView.stylus(action: Int, x: Float, y: Float, time: Long) {
        val properties = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val coordinates = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
        MotionEvent.obtain(10L, time, action, 1, arrayOf(properties), arrayOf(coordinates), 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_STYLUS, 0).also { event -> try { onTouchEvent(event) } finally { event.recycle() } }
    }
}
