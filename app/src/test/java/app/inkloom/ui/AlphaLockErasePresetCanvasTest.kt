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
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Lock transparent pixels keeps a layer's pixels: an eraser-type brush used from the pen must not erase them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class AlphaLockErasePresetCanvasTest {
    @Test fun `an eraser-type brush in the pen cannot erase an alpha-locked layer`() {
        val paint = PixelTileSurface(400, 400).apply {
            beginWrite("filled").use { w -> for (y in 100 until 300) for (x in 150 until 250) w.setPixel(x, y, Color.RED); w.commit().close() }
        }
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            activeLayerId = "paint"
            layerOrder = listOf("paint")
            setRasterLayerSurfaces(mapOf("paint" to paint))
            alphaLockedLayers = setOf("paint")
            applyBrushPresetV5Configuration(BrushPresetV5(
                identity = PresetIdentity("eraser-brush", "Eraser brush", family = BrushFamily.INK, renderBrushId = "eraser-brush"),
                renderSeed = 1, output = BrushOutput.ERASE, tip = TipSettings(size = 60f),
                deposition = DepositionSettings(opacity = 1f, flow = 1f),
                dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings())), AppSettings())
            tool = EditorTool.PEN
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
        assertEquals(255, paint.pixelAt(200, 200) ushr 24)
    }
}
