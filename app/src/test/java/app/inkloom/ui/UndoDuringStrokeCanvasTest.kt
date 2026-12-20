package app.inkloom.ui

import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import app.inkloom.brushpresetv5.BrushFamily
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Undo pressed before the last stroke's pixels are worked out, or while the pen is still down. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class UndoDuringStrokeCanvasTest {
    private val surface = PixelTileSurface(400, 400)
    private val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
        layout(0, 0, 400, 400)
        activeLayerId = "paint"
        layerOrder = listOf("paint")
        setRasterLayerSurfaces(mapOf("paint" to surface))
        applyBrushPresetV5Configuration(BrushPresetV5(
            identity = PresetIdentity("pen", "Pen", family = BrushFamily.INK, renderBrushId = "pen"),
            renderSeed = 1, tip = TipSettings(size = 20f), deposition = DepositionSettings(opacity = 1f, flow = 1f),
            dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings())), AppSettings())
        tool = EditorTool.PEN
    }
    private var time = 10L

    private fun stylus(action: Int, x: Float, y: Float) {
        time += 8L
        val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val c = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
        MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
            .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
    }
    private fun line(y: Float, lift: Boolean = true) {
        stylus(MotionEvent.ACTION_DOWN, 100f, y)
        for (step in 1..10) stylus(MotionEvent.ACTION_MOVE, 100f + step * 20f, y)
        if (lift) stylus(MotionEvent.ACTION_UP, 300f, y)
    }
    private fun settle() { view.awaitV5StrokeWorkerIdleForTest(); shadowOf(Looper.getMainLooper()).idle() }
    private fun painted(y: Int) = surface.pixelAt(200, y) ushr 24 > 200

    @Test fun `undo right after the pen lifts takes back that stroke and leaves the one before`() {
        line(100f); settle()
        line(200f); view.undo()
        settle()
        assertTrue("the earlier stroke stays", painted(100))
        assertTrue("the new stroke is taken back", !painted(200))
        view.redo(); settle()
        assertTrue("and redo brings it back", painted(200))
        repeat(2) { line(300f); repeat(2) { view.undo() } }
        settle()
        assertEquals(false, painted(300))
    }

    @Test fun `undo while the pen is down drops the stroke being drawn and nothing else`() {
        line(100f); settle()
        line(200f, lift = false); view.undo()
        stylus(MotionEvent.ACTION_MOVE, 320f, 200f); stylus(MotionEvent.ACTION_UP, 320f, 200f)
        settle()
        assertTrue("the earlier stroke stays", painted(100))
        assertTrue("the stroke in progress is gone", !painted(200))
        line(300f); settle()
        assertTrue("the next stroke paints", painted(300))
    }
}
