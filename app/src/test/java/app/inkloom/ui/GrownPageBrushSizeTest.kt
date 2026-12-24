package app.inkloom.ui

import android.graphics.Color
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An infinite page that has grown is painted on with lines as thick as before. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class GrownPageBrushSizeTest {
    /** The page pixels across a line drawn down the middle of a page [pageWidth] wide. */
    private fun thickness(pageWidth: Int, brushWidth: Float?, onScreen: Boolean = false): Int {
        val surface = PixelTileSurface(pageWidth, 800)
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400 * 800 / pageWidth)
            pageModelWidth = pageWidth.toFloat(); pageModelHeight = 800f
            this.brushWidth = brushWidth
            activeLayerId = "ink"
            setRasterLayerSurfaces(mapOf("ink" to surface))
            applyBrushPresetV5Configuration(BrushPresetV5(
                identity = PresetIdentity("pen", "Pen", family = BrushFamily.INK, renderBrushId = "pen"), renderSeed = 1,
                tip = TipSettings(size = 40f, sizeOnScreen = onScreen), deposition = DepositionSettings(opacity = 1f, flow = 1f),
                dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings())), AppSettings())
            inkColor = Color.BLACK
            tool = EditorTool.PEN
        }
        fun stylus(action: Int, y: Float, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { x = 200f; this.y = y; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        val bottom = view.height * .9f
        stylus(MotionEvent.ACTION_DOWN, view.height * .1f, 10L)
        for (step in 1..8) stylus(MotionEvent.ACTION_MOVE, view.height * .1f + step * view.height * .1f, 10L + step * 8L)
        stylus(MotionEvent.ACTION_UP, bottom, 90L)
        view.awaitV5StrokeWorkerIdleForTest()
        shadowOf(Looper.getMainLooper()).idle()
        val painted = surface.snapshot()
        return (0 until pageWidth).count { painted.pixelAt(it, 400) ushr 24 > 127 }
    }

    @Test fun aLineIsAsThickOnAGrownPageAsBefore() {
        val before = thickness(1600, null)
        // The pen's anti-aliased edge lies inside its width.
        assertEquals(40f, before.toFloat(), 2f)
        assertEquals(before, thickness(3200, 1600f))
        // Without a kept width a brush follows its page, as on every ordinary page.
        assertEquals(80f, thickness(3200, null).toFloat(), 2f)
    }

    @Test fun aSizeOnScreenStaysThatSizeOnScreen() {
        // Both pages fill the same 400 view pixels, so the grown one's line is twice as many page pixels.
        assertEquals(40f, thickness(1600, null, onScreen = true).toFloat(), 2f)
        assertEquals(80f, thickness(3200, 1600f, onScreen = true).toFloat(), 2f)
    }
}
