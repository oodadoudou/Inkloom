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
import app.inkloom.document.FigureKind
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.FigureColorSource
import app.inkloom.settings.FigureLineFill
import app.inkloom.settings.FigureOptions
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** CSP's Line color and Fill color on the real canvas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class FigureLineFillCanvasTest {
    @Test fun `with line and fill the outline and the inside each take their own colour`() {
        val surface = PixelTileSurface(400, 400)
        val view = InkCanvasView(RuntimeEnvironment.getApplication()).apply {
            layout(0, 0, 400, 400)
            activeLayerId = "paint"
            setRasterLayerSurfaces(mapOf("paint" to surface))
            applyBrushPresetV5Configuration(BrushPresetV5(
                identity = PresetIdentity("pen", "Pen", family = BrushFamily.INK, renderBrushId = "pen"),
                renderSeed = 1, tip = TipSettings(size = 24f, hardness = 1f), deposition = DepositionSettings(opacity = 1f, flow = 1f),
                dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = false), tilt = TiltMappings())), AppSettings(), brushColor = Color.BLUE)
            secondaryInkColor = Color.RED
            tool = EditorTool.SHAPE
            shapeFigure = FigureKind.RECTANGLE
            figureTool.options = FigureOptions(lineFill = FigureLineFill.BOTH, lineColor = FigureColorSource.SUB,
                fillColor = FigureColorSource.USER, fillUserColor = Color.GREEN)
        }
        fun stylus(action: Int, x: Float, y: Float, time: Long) {
            val p = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
            val c = MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = .01f }
            MotionEvent.obtain(10L, time, action, 1, arrayOf(p), arrayOf(c), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
                .also { try { view.onTouchEvent(it) } finally { it.recycle() } }
        }
        stylus(MotionEvent.ACTION_DOWN, 100f, 100f, 10L)
        for (step in 1..6) stylus(MotionEvent.ACTION_MOVE, 100f + step * 30f, 100f + step * 30f, 10L + step * 8L)
        stylus(MotionEvent.ACTION_UP, 280f, 280f, 70L)
        view.awaitV5StrokeWorkerIdleForTest()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("the inside takes the fill's own colour", Color.GREEN, surface.pixelAt(190, 190))
        assertEquals("the outline takes the sub colour", Color.RED, surface.pixelAt(100, 190))
    }
}
