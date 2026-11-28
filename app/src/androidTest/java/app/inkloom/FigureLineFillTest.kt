package app.inkloom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.FigureKind
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.FigureLineFill
import app.inkloom.settings.FigureOptions
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's Line/Fill on the real canvas: a rectangle drawn as line and fill lands, and leaves, as one step. */
@RunWith(AndroidJUnit4::class)
class FigureLineFillTest {
    @Test fun rectangleDrawnAsLineAndFillIsFilledInTheSubColourAndUndoesInOneStep() {
        val surface = PixelTileSurface(400, 400)
        lateinit var view: InkCanvasView
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view = InkCanvasView(InstrumentationRegistry.getInstrumentation().targetContext).apply {
                layout(0, 0, 400, 400)
                activeLayerId = "paint"
                setRasterLayerSurfaces(mapOf("paint" to surface))
                // Installing the test brush selects the pen, so the tool is chosen after it.
                installV5TestInk(size = 20f, color = Color.BLUE)
                secondaryInkColor = Color.GREEN
                tool = EditorTool.SHAPE
                shapeFigure = FigureKind.RECTANGLE
                figureTool.options = FigureOptions(lineFill = FigureLineFill.BOTH)
            }
            view.stylus(MotionEvent.ACTION_DOWN, 100f, 100f, 10L)
            for (step in 1..6) view.stylus(MotionEvent.ACTION_MOVE, 100f + step * 30f, 100f + step * 30f, 10L + step * 8L)
            view.stylus(MotionEvent.ACTION_UP, 280f, 280f, 70L)
        }
        settle(view)
        // CSP's Line/Fill: the line in the main colour, the fill in the sub colour.
        assertEquals(Color.GREEN, surface.pixelAt(190, 190) or 0xff000000.toInt())
        assertEquals(Color.BLUE, surface.pixelAt(100, 190) or 0xff000000.toInt())
        assertNotEquals(0, Color.alpha(surface.pixelAt(190, 190)))
        assertNotEquals(0, Color.alpha(surface.pixelAt(100, 190)))
        assertEquals(0, Color.alpha(surface.pixelAt(320, 320)))

        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.undo() }
        assertEquals(0, Color.alpha(surface.pixelAt(190, 190)))
        assertEquals(0, Color.alpha(surface.pixelAt(100, 190)))
    }

    private fun settle(view: InkCanvasView) {
        view.awaitV5StrokeWorkerIdleForTest()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try { view.draw(Canvas(frame)) } finally { frame.recycle() }
        }
    }

    private fun InkCanvasView.stylus(action: Int, x: Float, y: Float, time: Long) {
        val properties = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val coordinates = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .8f; size = .01f }
        MotionEvent.obtain(10L, time, action, 1, arrayOf(properties), arrayOf(coordinates), 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_STYLUS, 0).also { event -> try { onTouchEvent(event) } finally { event.recycle() } }
    }
}
