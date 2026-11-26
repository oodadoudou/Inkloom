package app.inkloom

import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.color.TransparentInk
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientDefinition
import app.inkloom.document.LayerIds
import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.RasterGradientPaint
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The transparent drawing colour erases with the paint brush, fills and gradients, as CSP's does. */
@RunWith(AndroidJUnit4::class)
class TransparentDrawingColorTest {
    @Test fun aPaintBrushWithTheTransparentColourErasesWithItsOwnTip() {
        val surface = graySurface()
        val view = canvas(surface, SystemBrushCatalog.byId("system-g-pen"), TransparentInk.COLOR)
        drawLine(view)
        assertTrue("the stroke centre is cleared", surface.pixelAt(600, 600) ushr 24 < 8)
        assertEquals("away from the stroke stays", 0xFF808080.toInt(), surface.pixelAt(600, 200))
    }

    @Test fun theSameBrushPaintsAgainOnceAColourIsChosen() {
        val surface = graySurface()
        val view = canvas(surface, SystemBrushCatalog.byId("system-g-pen"), TransparentInk.COLOR)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view.applyBrushConfiguration(EditorTool.PEN, AppSettings(), SystemBrushCatalog.byId("system-g-pen"), 60f, 1f,
                0xFFFF0000.toInt(), EraserPreset.NORMAL_FREE)
            view.inkColor = 0xFFFF0000.toInt()
        }
        drawLine(view)
        val centre = surface.pixelAt(600, 600)
        assertEquals(0xFF, centre ushr 24)
        assertTrue("painted red: ${Integer.toHexString(centre)}", (centre ushr 16 and 0xff) > 0xF0 && (centre and 0xff) < 0x10)
    }

    @Test fun aFillWithTheTransparentColourClearsTheRegion() {
        val surface = graySurface()
        val view = canvas(surface, null, TransparentInk.COLOR)
        val mask = MaskTileSurface(SIZE, SIZE).apply {
            beginWrite("region").run {
                for (y in 100 until 300) for (x in 100 until 300) setAlpha(x, y, 255)
                commit().close()
            }
        }.snapshot()
        var result = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            result = view.paintFillIntoActiveRaster(mask, TransparentInk.COLOR.toUInt().toLong(), 1f, 0)
        }
        assertTrue(result)
        assertEquals(0, surface.pixelAt(200, 200))
        assertEquals(0xFF808080.toInt(), surface.pixelAt(400, 400))
    }

    @Test fun aGradientInTheTransparentColourReplacesPixelsSoItsClearEndErases() {
        val surface = graySurface()
        val definition = GradientDefinition(stops = listOf(GradientColorStop(0f, 0x00000000), GradientColorStop(1f, 0xFFFF0000)))
        val edit = requireNotNull(RasterGradientPaint.paint(surface, definition, 0f, 0f, SIZE.toFloat(), 0f,
            BrushBlendMode.NORMAL, null, preserveAlpha = false, replace = true))
        assertTrue("the clear end erases", surface.pixelAt(2, 10) ushr 24 < 8)
        val end = surface.pixelAt(SIZE - 2, 10)
        assertTrue("the opaque end paints red: ${Integer.toHexString(end)}", end ushr 24 > 0xF0 && (end ushr 16 and 0xff) > 0xF0 && (end and 0xff) == 0)
        surface.apply(edit.record, PixelTileSurface.HistoryDirection.UNDO)
        assertEquals(0xFF808080.toInt(), surface.pixelAt(2, 10))
        edit.record.close()
    }

    private fun canvas(surface: PixelTileSurface, brush: app.inkloom.model.ImportedBrush?, color: Int): InkCanvasView {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        lateinit var view: InkCanvasView
        instrumentation.runOnMainSync {
            view = InkCanvasView(instrumentation.targetContext).apply {
                layout(0, 0, SIZE, SIZE)
                activeLayerId = LayerIds.INK
                setRasterLayerSurfaces(mapOf(LayerIds.INK to surface))
                applyBrushConfiguration(EditorTool.PEN, AppSettings(), brush, 60f, 1f, color, EraserPreset.NORMAL_FREE)
            }
        }
        return view
    }

    private fun drawLine(view: InkCanvasView) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            view.onTouchEvent(stylusEvent(MotionEvent.ACTION_DOWN, 200f, 600f, 1L))
            for (step in 1..40) view.onTouchEvent(stylusEvent(MotionEvent.ACTION_MOVE, 200f + step * 20f, 600f, 1L + step * 8L))
            view.onTouchEvent(stylusEvent(MotionEvent.ACTION_UP, 1000f, 600f, 340L))
        }
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.runOnMainSync { }
    }

    private fun graySurface() = PixelTileSurface(SIZE, SIZE).apply {
        beginWrite("gray").run {
            val tiles = (SIZE + tileSize - 1) / tileSize
            for (row in 0 until tiles) for (column in 0 until tiles) {
                editTile(PixelTileKey(column, row), PixelRect(0, 0, tileSize, tileSize)) { values, _ -> values.fill(0xFF808080.toInt()) }
            }
            commit().close()
        }
    }

    private fun stylusEvent(action: Int, x: Float, y: Float, time: Long): MotionEvent {
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coordinates = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .05f })
        return MotionEvent.obtain(1L, time, action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
    }

    private companion object {
        const val SIZE = 1200
    }
}
