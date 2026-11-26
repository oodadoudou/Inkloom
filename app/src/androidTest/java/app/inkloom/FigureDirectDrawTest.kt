package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.FigureKind
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's Direct draw: shape-tool figures are strokes of the current brush on the layer, one undo step each. */
@RunWith(AndroidJUnit4::class)
class FigureDirectDrawTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()

    @Test fun aRectangleFigureIsOneBrushStrokeAndOneUndoStep() {
        val surface = PixelTileSurface(200, 200)
        var objects = 0
        val view = canvas(surface) {
            shapeFigure = FigureKind.RECTANGLE
            onShapeCommitted = { objects++ }
            // The brush configuration also applies the settings' finger drawing; these contacts are fingers.
            applyBrushConfiguration(EditorTool.SHAPE, AppSettings(fingerDrawing = true), null, 40f, 1f, Color.BLACK, EraserPreset.NORMAL_FREE)
        }
        assertTrue("finger contacts draw", view.fingerDrawingEnabled)
        send(view, 0L, MotionEvent.ACTION_DOWN, 40f, 40f)
        send(view, 20L, MotionEvent.ACTION_MOVE, 100f, 100f)
        send(view, 40L, MotionEvent.ACTION_MOVE, 160f, 140f)
        send(view, 60L, MotionEvent.ACTION_UP, 160f, 140f)
        settle(view)
        assertEquals("no shape object", 0, objects)
        assertTrue("top side", inked(surface, 100, 40)); assertTrue("right side", inked(surface, 160, 90))
        assertTrue("bottom side", inked(surface, 100, 140)); assertTrue("left side", inked(surface, 40, 90))
        assertEquals("its inside stays empty", 0, Color.alpha(surface.pixelAt(100, 90)))
        instrumentation.runOnMainSync { view.undo() }
        assertTrue("one undo removes the whole figure", (0 until 200 step 4).all { y -> (0 until 200 step 4).all { x -> surface.pixelAt(x, y) == 0 } })
    }

    @Test fun aPolylineOnAPixelPageIsWholePixels() {
        val surface = PixelTileSurface(32, 32)
        val view = canvas(surface) {
            pixelArt = true; pageModelWidth = 32f; pageModelHeight = 32f
            shapeFigure = FigureKind.POLYLINE
        }
        tapAt(view, 0L, 25f, 25f); tapAt(view, 1_000L, 175f, 25f); tapAt(view, 2_000L, 175f, 175f)
        assertEquals("nothing is painted while placing points", 0, alphas(surface).count { it > 0 })
        tapAt(view, 2_100L, 176f, 175f)
        settle(view)
        assertTrue("the polyline is on the layer", alphas(surface).count { it == 255 } >= 40)
        assertTrue("only whole pixels: ${alphas(surface).toSet()}", alphas(surface).all { it == 0 || it == 255 })
        assertEquals("open: no closing side", 0, Color.alpha(surface.pixelAt(16, 16)))
    }

    private fun alphas(surface: PixelTileSurface) = (0 until 32).flatMap { y -> (0 until 32).map { x -> Color.alpha(surface.pixelAt(x, y)) } }

    private fun inked(surface: PixelTileSurface, x: Int, y: Int) =
        (-3..3).any { dy -> (-3..3).any { dx -> Color.alpha(surface.pixelAt(x + dx, y + dy)) > 0 } }

    private fun settle(view: InkCanvasView) {
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.waitForIdleSync()
    }

    private fun canvas(surface: PixelTileSurface, block: InkCanvasView.() -> Unit): InkCanvasView {
        lateinit var result: InkCanvasView
        instrumentation.runOnMainSync {
            result = InkCanvasView(ApplicationProvider.getApplicationContext()).apply {
                layout(0, 0, 200, 200)
                tool = EditorTool.SHAPE; fingerDrawingEnabled = true
                activeLayerId = "ink"; pagePaperColor = Color.WHITE
                setRasterLayerSurfaces(mapOf("ink" to surface))
                onRasterLayerCommitted = { }
                block()
            }
        }
        return result
    }

    private fun tapAt(view: InkCanvasView, time: Long, x: Float, y: Float) {
        send(view, time, MotionEvent.ACTION_DOWN, x, y)
        send(view, time + 30L, MotionEvent.ACTION_UP, x, y)
    }

    private fun send(view: InkCanvasView, time: Long, action: Int, x: Float, y: Float) {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        val coords = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .1f; touchMajor = 8f }
        val event = MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { instrumentation.runOnMainSync { view.onTouchEvent(event) } } finally { event.recycle() }
    }
}
