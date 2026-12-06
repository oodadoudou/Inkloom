package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.document.BrushTaperMode
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** An imported brush with starting and ending taper draws pointed ends through the real canvas. */
@RunWith(AndroidJUnit4::class)
class TaperedStrokeCanvasTest {
    @Test
    fun importedTaperDrawsPointedEndsAsOneUndoStep() {
        val (surface, pixels) = drawLine(tapered = true)
        assertEquals("One contact publishes exactly one generation", 1L, surface.revision)
        val columns = inkColumns(pixels)
        val middle = thickness(pixels, (columns.first + columns.last) / 2)
        assertTrue("start ${thickness(pixels, columns.first + 4)} middle $middle", thickness(pixels, columns.first + 4) < middle / 2)
        assertTrue("end ${thickness(pixels, columns.last - 4)} middle $middle", thickness(pixels, columns.last - 4) < middle / 2)
    }

    @Test
    fun brushWithoutTaperKeepsFullWidthEnds() {
        val (_, pixels) = drawLine(tapered = false)
        val columns = inkColumns(pixels)
        val middle = thickness(pixels, (columns.first + columns.last) / 2)
        assertTrue(thickness(pixels, columns.last - 4) >= middle - 2)
    }

    private fun drawLine(tapered: Boolean): Pair<PixelTileSurface, IntArray> {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val surface = PixelTileSurface(SIZE, SIZE)
        val source = ImportedBrush(
            id = "tapered-sut", name = "Tapered SUT", format = BrushFormat.SUT,
            compatibility = Compatibility.HIGH, sizeBytes = 0L, report = emptyList(),
            taperMode = BrushTaperMode.DISTANCE,
            taperStartEnabled = tapered, taperStartLength = 160f, taperStartMinimum = 0f,
            taperEndEnabled = tapered, taperEndLength = 160f, taperEndMinimum = 0f,
        )
        val brush = BrushPresetV5Import.convertDecodedSource(source)
        val view = InkCanvasView(instrumentation.targetContext).apply {
            layout(0, 0, SIZE, SIZE)
            setRasterLayerSurfaces(mapOf(app.inkloom.document.LayerIds.INK to surface))
        }
        instrumentation.runOnMainSync {
            view.applyBrushConfiguration(EditorTool.PEN, AppSettings(), brush, 24f, 1f, Color.BLACK, EraserPreset.NORMAL_FREE)
            view.onTouchEvent(stylusEvent(MotionEvent.ACTION_DOWN, 200f, 600f, 1L))
            for (step in 1..40) view.onTouchEvent(stylusEvent(MotionEvent.ACTION_MOVE, 200f + step * 20f, 600f, 1L + step * 8L))
            view.onTouchEvent(stylusEvent(MotionEvent.ACTION_UP, 1000f, 600f, 340L))
        }
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.runOnMainSync { }
        return surface to surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, SIZE, SIZE))
    }

    private fun inkColumns(pixels: IntArray): IntRange {
        val columns = (0 until SIZE).filter { x -> thickness(pixels, x) > 0 }
        return columns.first()..columns.last()
    }

    private fun thickness(pixels: IntArray, x: Int) = (0 until SIZE).count { y -> pixels[y * SIZE + x] ushr 24 > 127 }

    private fun stylusEvent(action: Int, x: Float, y: Float, time: Long): MotionEvent {
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coordinates = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .05f })
        return MotionEvent.obtain(1L, time, action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
    }

    private companion object {
        const val SIZE = 1200
    }
}
