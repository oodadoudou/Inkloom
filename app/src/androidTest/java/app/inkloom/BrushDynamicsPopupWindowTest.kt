package app.inkloom

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.brushpresetv5.BrushDynamicsChannels
import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.EditorCurves
import app.inkloom.brushpresetv5.PressureCurveShape
import app.inkloom.document.ShapeKind
import app.inkloom.model.EditorTool
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.AppSettings
import app.inkloom.ui.WorkspaceToolPropertiesPanel
import app.inkloom.ui.rememberBrushDynamicsBinding
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The Size, Opacity and Flow rows of the Tool property panel open a dynamics popup beside them. */
class BrushDynamicsPopupWindowTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val pencil = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })
    private val size = BrushDynamicsChannels.channel("size")!!
    private var preset by mutableStateOf(BrushDynamicsChannels.withPressure(pencil, size, true))
    private var finished = 0

    private val popup = SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle)

    private fun showPanel() {
        compose.setContent {
            val binding = rememberBrushDynamicsBinding(preset, { preset = it }, { finished++ })
            Box(Modifier.width(320.dp).height(640.dp)) {
                WorkspaceToolPropertiesPanel(
                    tool = EditorTool.PEN, brushSize = 12f, brushOpacity = 1f, settings = AppSettings(),
                    onBrushSize = {}, onBrushOpacity = {}, onSettings = {},
                    brushDynamics = binding,
                )
            }
        }
    }

    @Test fun sizeButtonCurveDragAndTapOutsideChangeTheWidthCurve() {
        showPanel()
        val before = preset.dynamics.pressure.widthCurve
        compose.onNodeWithContentDescription("Size dynamics").performClick()
        compose.onNodeWithContentDescription("Pressure curve").performTouchInput {
            down(center); moveBy(Offset(0f, -height * .25f)); moveBy(Offset(0f, -height * .1f)); up()
        }
        compose.waitForIdle()
        tapOutsideThePopup()
        compose.waitUntil(5_000) { compose.onAllNodes(popup).fetchSemanticsNodes().isEmpty() }
        val after = preset.dynamics.pressure.widthCurve
        assertNotEquals(before, after)
        assertTrue("dragging up raised the response at half pressure",
            EditorCurves.evaluate(after, .5f) > EditorCurves.evaluate(before, .5f) + .1f)
        assertTrue("the drag finished once", finished >= 1)
    }

    @Test fun presetsMinimumAndSwitchesApplyAtOnce() {
        showPanel()
        compose.onNodeWithContentDescription("Size dynamics").performClick()
        compose.onNodeWithContentDescription("Hard").performClick()
        compose.waitForIdle()
        assertEquals(EditorCurves.controlPoints(PressureCurveShape.HARD), preset.dynamics.pressure.widthCurve)
        compose.onNodeWithContentDescription("Linear").performClick()
        compose.waitForIdle()
        assertTrue(preset.dynamics.pressure.widthCurve.isEmpty())
        compose.onNodeWithContentDescription("Minimum").performTouchInput { down(Offset(width * .5f, height / 2f)); moveBy(Offset(-width * .4f, 0f)); up() }
        compose.waitForIdle()
        assertTrue("minimum lowered: ${preset.dynamics.pressure.widthMinimum}", preset.dynamics.pressure.widthMinimum < pencil.dynamics.pressure.widthMinimum)
        compose.onNodeWithText("Pressure").performClick()
        compose.waitForIdle()
        assertFalse(preset.dynamics.pressure.widthEnabled)
        compose.onNodeWithContentDescription("Pressure curve").assertDoesNotExist()
    }

    @Test fun draggingAPointOffTheGraphRemovesIt() {
        preset = BrushDynamicsChannels.withShape(preset, size, PressureCurveShape.SOFT)
        showPanel()
        compose.onNodeWithContentDescription("Size dynamics").performClick()
        compose.onNodeWithContentDescription("Pressure curve").performTouchInput {
            val inset = 10.dp.toPx()
            val point = Offset(inset + (width - 2 * inset) * .5f, inset + (height - 2 * inset) * (1f - .72f))
            down(point); moveBy(Offset(0f, height * .6f)); moveBy(Offset(0f, height * .8f)); up()
        }
        compose.waitForIdle()
        assertTrue("the soft curve's middle point is gone, leaving linear", preset.dynamics.pressure.widthCurve.isEmpty())
    }

    @Test fun opacityAndFlowHaveTheirOwnPopups() {
        showPanel()
        compose.onNodeWithContentDescription("Opacity dynamics").performClick()
        compose.onNodeWithText("Pressure").performClick()
        compose.waitForIdle()
        assertEquals(!pencil.dynamics.pressure.depositionEnabled, preset.dynamics.pressure.depositionEnabled)
        // CSP's opacity dynamics also take Tilt, Speed and Random.
        compose.onNodeWithText("Tilt").assertExists()
        tapOutsideThePopup()
        compose.waitUntil(5_000) { compose.onAllNodes(popup).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Flow dynamics").performClick()
        compose.onNodeWithText("Pressure").performClick()
        compose.waitForIdle()
        assertEquals(!pencil.dynamics.pressure.flowEnabled, preset.dynamics.pressure.flowEnabled)
    }

    @Test fun thePopupFitsAPhoneWidthWindow() {
        showPanel()
        compose.onNodeWithContentDescription("Size dynamics").performClick()
        compose.onNode(popup).assertIsDisplayed()
        val bounds = compose.onNode(popup).fetchSemanticsNode().boundsInRoot
        val widthDp = with(compose.density) { bounds.width.toDp() }
        assertTrue("popup is $widthDp wide", widthDp <= 304.dp)
        compose.onNodeWithContentDescription("Pressure curve").assertIsDisplayed()
    }

    @Test fun aBrushWithoutPressureGetsNoDynamicsButton() {
        preset = pencil.copy(identity = pencil.identity.copy(family = BrushFamily.DECORATION))
        showPanel()
        compose.onNodeWithContentDescription("Size").assertIsDisplayed()
        compose.onNodeWithContentDescription("Size dynamics").assertDoesNotExist()
    }

    /** A real tap on the panel's start edge, outside the popup, so the popup window sees it. */
    private fun tapOutsideThePopup() {
        val row = compose.onNodeWithContentDescription("Size").fetchSemanticsNode().boundsInWindow
        val origin = IntArray(2).also { compose.activity.window.decorView.getLocationOnScreen(it) }
        val x = origin[0] + row.left + with(compose.density) { 6.dp.toPx() }
        val y = origin[1] + row.top - with(compose.density) { 20.dp.toPx() }
        tap(x, y.coerceAtLeast(origin[1] + 4f))
    }

    private fun tap(x: Float, y: Float) {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val time = SystemClock.uptimeMillis()
        listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
            val event = MotionEvent.obtain(time, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
            try { assertTrue(automation.injectInputEvent(event, true)) } finally { event.recycle() }
        }
        compose.waitForIdle()
    }
}
