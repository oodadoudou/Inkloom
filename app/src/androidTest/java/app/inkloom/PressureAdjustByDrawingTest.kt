package app.inkloom

import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import app.inkloom.document.PressureCalibrationFit
import app.inkloom.settings.AppSettings
import app.inkloom.ui.PressureSamples
import app.inkloom.ui.PressureScratchpad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test

/** Pen pressure settings > Adjust by drawing: the test pad keeps the raw pressures and fits only once there are enough. */
class PressureAdjustByDrawingTest {
    @get:Rule val compose = createComposeRule()

    private fun stylus(action: Int, pressure: Float, time: Long): MotionEvent {
        val props = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS }
        val coords = MotionEvent.PointerCoords().apply { x = 10f + time; y = 10f; this.pressure = pressure }
        return MotionEvent.obtain(0L, time, action, 1, arrayOf(props), arrayOf(coords), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
    }

    @Test fun samplesKeepDownAndMovePressuresAndFitOnceThereAreEnough() {
        val samples = PressureSamples()
        val down = stylus(MotionEvent.ACTION_DOWN, .2f, 0L)
        samples.add(down); down.recycle()
        repeat(PressureCalibrationFit.MINIMUM_SAMPLES) { i ->
            val move = stylus(MotionEvent.ACTION_MOVE, .2f + i * .02f, i + 1L)
            samples.add(move); move.recycle()
        }
        val up = stylus(MotionEvent.ACTION_UP, 0f, 100L)
        samples.add(up); up.recycle()
        assertEquals(PressureCalibrationFit.MINIMUM_SAMPLES + 1, samples.count)
        assertNotNull(PressureCalibrationFit.fit(samples.snapshot()))
        samples.clear()
        assertEquals(0, samples.count)
    }

    @Test fun adjustWaitsForStrokesOnThePad() {
        compose.setContent { PressureScratchpad(AppSettings()) {} }
        compose.onNodeWithText("Adjust by drawing").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Clear test pad").assertExists()
    }
}
