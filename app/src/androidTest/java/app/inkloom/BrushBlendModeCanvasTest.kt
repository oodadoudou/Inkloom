package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.document.GradientColorStop
import app.inkloom.document.GradientDefinition
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.EraserPreset
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.RasterGradientPaint
import app.inkloom.ui.applyBrushConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Imported brush blending modes and watercolor edges land through the real canvas as one undo step. */
@RunWith(AndroidJUnit4::class)
class BrushBlendModeCanvasTest {
    @Test
    fun multiplyBrushDarkensTheLayerInsteadOfCoveringIt() {
        val surface = graySurface()
        val pixels = drawLine(surface, brush(compositeMode = MULTIPLY_CODE), Color.RED)
        assertEquals("One contact publishes exactly one generation", 2L, surface.revision)
        val centre = pixels[600 * SIZE + 600]
        assertEquals(0xFF, centre ushr 24)
        assertTrue("red ${centre ushr 16 and 0xff}", (centre ushr 16 and 0xff) in 0x7C..0x84)
        assertTrue("green ${centre ushr 8 and 0xff}", (centre ushr 8 and 0xff) < 8)
    }

    @Test
    fun watercolorEdgeDarkensTheStrokeRim() {
        val surface = PixelTileSurface(SIZE, SIZE)
        val pixels = drawLine(surface, brush(waterEdge = true), Color.rgb(80, 160, 240))
        val column = (0 until SIZE).filter { y -> pixels[y * SIZE + 600] ushr 24 > 0 }
        val rim = pixels[column.first() * SIZE + 600]
        val centre = pixels[600 * SIZE + 600]
        fun straightBlue(pixel: Int) = (pixel and 0xff) * 255 / maxOf(1, pixel ushr 24)
        assertTrue("rim ${straightBlue(rim)} centre ${straightBlue(centre)}", straightBlue(rim) < straightBlue(centre))
    }

    @Test
    fun gradientWithBlendingModeComposesIntoTheLayer() {
        val surface = graySurface()
        val definition = GradientDefinition(stops = listOf(GradientColorStop(0f, 0xFFFF0000), GradientColorStop(1f, 0xFFFF0000)))
        val edit = requireNotNull(RasterGradientPaint.paint(surface, definition, 0f, 0f, SIZE.toFloat(), 0f,
            BrushBlendMode.MULTIPLY, null, preserveAlpha = false))
        assertEquals(0xFF800000.toInt(), surface.pixelAt(10, 10))
        surface.apply(edit.record, PixelTileSurface.HistoryDirection.UNDO)
        assertEquals(0xFF808080.toInt(), surface.pixelAt(10, 10))
        edit.record.close()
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

    private fun brush(compositeMode: Int = 0, waterEdge: Boolean = false) = BrushPresetV5Import.convertDecodedSource(ImportedBrush(
        id = "blend-sut", name = "Blend SUT", format = BrushFormat.SUT,
        compatibility = Compatibility.HIGH, sizeBytes = 0L, report = emptyList(),
        procreateBrushBlendMode = compositeMode,
        waterEdgeEnabled = waterEdge, waterEdgeRadius = 12f, waterEdgeOpacity = .3f, waterEdgeDarkness = 1f,
    ))

    private fun drawLine(surface: PixelTileSurface, brush: ImportedBrush, color: Int): IntArray {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val view = InkCanvasView(instrumentation.targetContext).apply {
            layout(0, 0, SIZE, SIZE)
            setRasterLayerSurfaces(mapOf(app.inkloom.document.LayerIds.INK to surface))
        }
        instrumentation.runOnMainSync {
            view.applyBrushConfiguration(EditorTool.PEN, AppSettings(), brush, 60f, 1f, color, EraserPreset.NORMAL_FREE)
            view.onTouchEvent(stylusEvent(MotionEvent.ACTION_DOWN, 200f, 600f, 1L))
            for (step in 1..40) view.onTouchEvent(stylusEvent(MotionEvent.ACTION_MOVE, 200f + step * 20f, 600f, 1L + step * 8L))
            view.onTouchEvent(stylusEvent(MotionEvent.ACTION_UP, 1000f, 600f, 340L))
        }
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.runOnMainSync { }
        return surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, SIZE, SIZE))
    }

    private fun stylusEvent(action: Int, x: Float, y: Float, time: Long): MotionEvent {
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coordinates = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .05f })
        return MotionEvent.obtain(1L, time, action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
    }

    private companion object {
        const val SIZE = 1200
        const val MULTIPLY_CODE = 2
    }
}
