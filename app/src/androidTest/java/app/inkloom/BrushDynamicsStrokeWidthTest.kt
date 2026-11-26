package app.inkloom

import android.graphics.Color
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushDynamicsChannels
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DepositionSettings
import app.inkloom.brushpresetv5.DynamicsSettings
import app.inkloom.brushpresetv5.PresetIdentity
import app.inkloom.brushpresetv5.PressureMappings
import app.inkloom.brushpresetv5.TiltMappings
import app.inkloom.brushpresetv5.TipSettings
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.settings.AppSettings
import app.inkloom.ui.BrushDynamicsContent
import app.inkloom.ui.InkCanvasView
import app.inkloom.ui.applyBrushPresetV5Configuration
import app.inkloom.ui.rememberBrushDynamicsBinding
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A curve dragged in the dynamics popup reaches the strokes the canvas draws. */
class BrushDynamicsStrokeWidthTest {
    @get:Rule val compose = createComposeRule()

    private val linear = BrushPresetV5(
        identity = PresetIdentity("dynamics-width-ink", "Dynamics width ink", family = BrushFamily.INK, renderBrushId = "dynamics-width-ink"),
        renderSeed = 0x5EED,
        tip = TipSettings(size = 40f, hardness = 1f),
        deposition = DepositionSettings(opacity = 1f, flow = 1f),
        dynamics = DynamicsSettings(pressure = PressureMappings(widthEnabled = true, widthMinimum = 0f), tilt = TiltMappings()),
    )
    private var preset by mutableStateOf(linear)

    @Test fun loweringTheCurveInThePopupThinsTheStroke() {
        compose.setContent {
            val binding = rememberBrushDynamicsBinding(preset, { preset = it }, {})
            binding?.values("size")?.let { BrushDynamicsContent(it, binding) }
        }
        compose.onNodeWithContentDescription("Pressure curve").performTouchInput {
            down(center); moveBy(Offset(0f, height * .2f)); moveBy(Offset(0f, height * .15f)); up()
        }
        compose.waitForIdle()
        val edited = preset
        assertTrue("the drag changed the curve", edited.dynamics.pressure.widthCurve.isNotEmpty())
        val wide = middleThickness(linear)
        val thin = middleThickness(edited)
        assertTrue("linear $wide, lowered $thin", thin in 1..(wide * 2 / 3))
        assertTrue(BrushDynamicsChannels.forPreset("size", edited)!!.pressure)
    }

    private fun middleThickness(brush: BrushPresetV5): Int {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val surface = PixelTileSurface(SIZE, SIZE)
        val view = InkCanvasView(instrumentation.targetContext).apply {
            layout(0, 0, SIZE, SIZE)
            setRasterLayerSurfaces(mapOf(app.inkloom.document.LayerIds.INK to surface))
        }
        instrumentation.runOnMainSync {
            view.applyBrushPresetV5Configuration(brush, AppSettings(), brushColor = Color.BLACK)
            view.onTouchEvent(stylus(MotionEvent.ACTION_DOWN, 100f, 400f, 1L))
            for (step in 1..30) view.onTouchEvent(stylus(MotionEvent.ACTION_MOVE, 100f + step * 20f, 400f, 1L + step * 8L))
            view.onTouchEvent(stylus(MotionEvent.ACTION_UP, 700f, 400f, 260L))
        }
        view.awaitV5StrokeWorkerIdleForTest()
        instrumentation.runOnMainSync { }
        val pixels = surface.snapshot().copyPremultipliedPixels(PixelRect(0, 0, SIZE, SIZE))
        return (0 until SIZE).count { y -> pixels[y * SIZE + 400] ushr 24 > 127 }
    }

    private fun stylus(action: Int, x: Float, y: Float, time: Long): MotionEvent {
        val properties = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coordinates = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = .5f; size = .05f })
        return MotionEvent.obtain(1L, time, action, 1, properties, coordinates, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
    }

    private companion object {
        const val SIZE = 800
    }
}
