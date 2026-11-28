package app.inkloom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.AntiOverflowSettings
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.EraseSettings
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** CSP's Anti-overflow and Erase on all layers on the real canvas. */
@RunWith(AndroidJUnit4::class)
class ReferenceLayerBrushTest {
    @Test fun eraseOnAllLayersErasesEveryUnlockedLayerAndOneUndoRestoresThem() {
        val layers = linkedMapOf("a" to filled(Color.RED), "b" to filled(Color.GREEN), "locked" to filled(Color.BLUE))
        val view = view(layers).apply {
            setProtectedLayerIds(setOf("locked"))
            // Installing the test brush selects the pen, so the tool is chosen after it.
            installV5TestInk(size = 60f, output = BrushOutput.ERASE, erase = EraseSettings(allLayers = true))
            tool = EditorTool.ERASER
        }
        stroke(view, 40f to 200f, 360f to 200f)
        assertEquals(0, Color.alpha(layers.getValue("a").pixelAt(200, 200)))
        assertEquals(0, Color.alpha(layers.getValue("b").pixelAt(200, 200)))
        assertEquals(Color.BLUE, layers.getValue("locked").pixelAt(200, 200))

        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.undo() }
        assertEquals(Color.RED, layers.getValue("a").pixelAt(200, 200))
        assertEquals(Color.GREEN, layers.getValue("b").pixelAt(200, 200))
    }

    @Test fun antiOverflowStrokeAcrossTheLineArtPaintsBothSidesButNeverTheLine() {
        // A black 8 px square outline from 100 to 300 on the reference layer.
        val lines = PixelTileSurface(400, 400).also { surface ->
            surface.beginWrite("line art").use { write ->
                for (y in 100 until 300) for (x in 100 until 300) {
                    if (x < 108 || x >= 292 || y < 108 || y >= 292) write.setPixel(x, y, Color.BLACK)
                }
                write.commit().close()
            }
        }
        val paint = PixelTileSurface(400, 400)
        val view = view(linkedMapOf("paint" to paint, "lines" to lines)).apply {
            referenceLayerIds = setOf("lines")
            installV5TestInk(size = 40f, color = Color.RED, antiOverflow = AntiOverflowSettings(enabled = true))
            tool = EditorTool.PEN
        }
        stroke(view, 200f to 200f, 390f to 200f)
        assertNotEquals("inside", 0, Color.alpha(paint.pixelAt(250, 200)))
        assertNotEquals("outside, where the brush centre went", 0, Color.alpha(paint.pixelAt(360, 200)))
        for (x in 292 until 300) assertEquals("paint on the line at x=$x", 0, Color.alpha(paint.pixelAt(x, 200)))
    }

    private fun view(surfaces: Map<String, PixelTileSurface>): InkCanvasView {
        lateinit var view: InkCanvasView
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view = InkCanvasView(InstrumentationRegistry.getInstrumentation().targetContext).apply {
                layout(0, 0, 400, 400)
                activeLayerId = surfaces.keys.first()
                layerOrder = surfaces.keys.toList()
                setRasterLayerSurfaces(surfaces)
            }
        }
        return view
    }

    private fun filled(color: Int) = PixelTileSurface(400, 400).also { surface ->
        surface.beginWrite("fill").use { write ->
            for (y in 0 until 400) for (x in 0 until 400) write.setPixel(x, y, color)
            write.commit().close()
        }
    }

    private fun stroke(view: InkCanvasView, from: Pair<Float, Float>, to: Pair<Float, Float>) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.stylus(MotionEvent.ACTION_DOWN, from, 10L)
            for (step in 1..8) {
                val t = step / 8f
                view.stylus(MotionEvent.ACTION_MOVE, (from.first + (to.first - from.first) * t) to (from.second + (to.second - from.second) * t), 10L + step * 8L)
            }
            view.stylus(MotionEvent.ACTION_UP, to, 90L)
        }
        view.awaitV5StrokeWorkerIdleForTest()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val frame = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            try { view.draw(Canvas(frame)) } finally { frame.recycle() }
        }
    }

    private fun InkCanvasView.stylus(action: Int, at: Pair<Float, Float>, time: Long) {
        val properties = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val coordinates = MotionEvent.PointerCoords().apply { x = at.first; y = at.second; pressure = .8f; size = .01f }
        MotionEvent.obtain(10L, time, action, 1, arrayOf(properties), arrayOf(coordinates), 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_STYLUS, 0).also { event -> try { onTouchEvent(event) } finally { event.recycle() } }
    }
}
