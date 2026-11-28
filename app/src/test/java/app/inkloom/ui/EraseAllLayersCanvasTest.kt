package app.inkloom.ui

import android.graphics.Color
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushOutput
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.EraseSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.document.PageCrop
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorStroke
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Erase on all layers on the real canvas: a vector layer's lines are cut too, in the same undo step. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class EraseAllLayersCanvasTest {
    @Test fun `an all-layers eraser cuts the lines of a vector layer and one undo brings them back`() {
        val line = VectorStroke(points = listOf(.1f, .5f, 1f, .9f, .5f, 1f), colorArgb = Color.BLACK, diameter = .01f)
        val vector = VectorLayerContent(listOf(line))
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            activeLayerId = "paint"
            layerOrder = listOf("paint", "lines")
            setRasterLayerSurfaces(mapOf("paint" to PixelTileSurface(400, 400), "lines" to PixelTileSurface(400, 400)))
            setVectorLayers(mapOf("lines" to vector), PageCrop())
            applyBrushPresetV5Configuration(BrushPresetV5(
                identity = PresetIdentity("all-layers-eraser", "Eraser", family = BrushFamily.INK, renderBrushId = "all-layers-eraser"),
                renderSeed = 1, output = BrushOutput.ERASE, tip = TipSettings(size = 60f),
                deposition = DepositionSettings(opacity = 1f, flow = 1f),
                dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings()),
                erase = EraseSettings(allLayers = true)), AppSettings())
            tool = EditorTool.ERASER
        }
        fun stylus(action: Int, x: Float, y: Float, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 200f, 120f, 10L)
        for (step in 1..8) stylus(MotionEvent.ACTION_MOVE, 200f, 120f + step * 20f, 10L + step * 8L)
        stylus(MotionEvent.ACTION_UP, 200f, 280f, 90L)
        view.awaitV5StrokeWorkerIdleForTest()
        shadowOf(Looper.getMainLooper()).idle()

        val cut = requireNotNull(view.vectorContent("lines"))
        assertTrue("the line is cut where the eraser crossed it: ${cut.strokes.size} pieces", cut.strokes.size == 2)
        view.undo()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(vector, view.vectorContent("lines"))
    }
}
