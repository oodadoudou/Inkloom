package app.inkloom

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.inkloom.ui.DynamicsState
import app.inkloom.ui.PropertyBar
import app.inkloom.ui.PropertyChoice
import app.inkloom.ui.PropertySwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PropertyRowWindowTest {
    @get:Rule val compose = createComposeRule()

    private var value by mutableFloatStateOf(.35f)
    private var finished = 0
    private var cancelled = 0
    private var dynamicsOpened = 0

    private fun showFlowBar(dynamics: DynamicsState? = DynamicsState.OFF) {
        compose.setContent {
            PropertyBar("Flow", value, 0f..1f, { value = it }, { finished++ }, { "${(it * 100).toInt()}%" },
                dynamics = dynamics, onDynamics = { dynamicsOpened++ }, modifier = Modifier.width(300.dp),
                onCancel = { cancelled++ })
        }
    }

    @Test fun aTapTypesInPlaceAsShown() {
        showFlowBar()
        compose.onNodeWithText("35%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Flow").performClick()
        compose.onNodeWithContentDescription("Flow input").assertIsDisplayed().assertTextEquals("35")
        compose.onNodeWithContentDescription("Flow input").performTextReplacement("50")
        compose.onNodeWithContentDescription("Flow input").performImeAction()
        compose.waitForIdle()
        assertEquals(.5f, value, .0001f)
        assertEquals(1, finished)
        compose.onNodeWithText("50%").assertIsDisplayed()
        compose.onNodeWithContentDescription("Flow").performClick()
        compose.onNodeWithContentDescription("Flow input").performTextReplacement("abc")
        compose.onNodeWithContentDescription("Flow input").performImeAction()
        compose.waitForIdle()
        assertEquals("text that isn't a number changes nothing", .5f, value, .0001f)
        assertEquals(1, finished)
    }

    @Test fun aDragAnywhereChangesTheValueAndFinishesOnce() {
        showFlowBar()
        compose.onNodeWithContentDescription("Flow").performTouchInput {
            down(Offset(width * .4f, height / 2f)); moveBy(Offset(width * .2f, 0f)); moveBy(Offset(width * .1f, 0f)); up()
        }
        compose.waitForIdle()
        assertTrue("dragging right raised the value: $value", value in .5f..(.7f))
        assertEquals(1, finished)
        assertEquals(0, cancelled)
        compose.onNodeWithContentDescription("Flow input").assertDoesNotExist()
    }

    @Test fun accessibilitySetsProgressAndSteps() {
        showFlowBar()
        val bar = compose.onNodeWithContentDescription("Flow")
        bar.performSemanticsAction(SemanticsActions.SetProgress) { it(.8f) }
        compose.waitForIdle()
        assertEquals(.8f, value, .0001f)
        assertEquals("one accessible change is one finished gesture", 1, finished)
        val actions = bar.fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions).orEmpty()
        assertEquals(listOf("Decrease", "Increase"), actions.map { it.label })
        compose.runOnIdle { actions.first { it.label == "Increase" }.action() }
        compose.waitForIdle()
        assertEquals(.81f, value, .0001f)
        assertEquals(2, finished)
        bar.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
    }

    @Test fun holdingAnEndStepsTheValue() {
        showFlowBar()
        compose.onNodeWithContentDescription("Flow").performTouchInput {
            down(Offset(width - 4f, height / 2f)); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 400); up()
        }
        compose.waitForIdle()
        assertTrue("holding the right end stepped up: $value", value > .355f)
        assertEquals(1, finished)
        compose.onNodeWithContentDescription("Flow input").assertDoesNotExist()
    }

    @Test fun theDynamicsButtonSitsBesideTheBarAndShowsItsState() {
        var state by mutableStateOf(DynamicsState.OFF)
        compose.setContent {
            PropertyBar("Size", 12f, 1f..200f, { }, { }, { "${it.toInt()} px" },
                dynamics = state, onDynamics = { dynamicsOpened++; state = DynamicsState.ON }, modifier = Modifier.width(300.dp))
        }
        val button = compose.onNodeWithContentDescription("Size dynamics")
        button.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Off"))
        val bar = compose.onNodeWithContentDescription("Size").fetchSemanticsNode().boundsInRoot
        val square = button.fetchSemanticsNode().boundsInRoot
        assertTrue("the button is right of the bar", square.left >= bar.right)
        assertEquals("a 28 dp square", square.width, square.height, 1f)
        button.performClick()
        compose.waitForIdle()
        assertEquals(1, dynamicsOpened)
        button.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "On"))
    }

    @Test fun withoutDynamicsThereIsNoButton() {
        compose.setContent {
            PropertyBar("Hardness", .5f, 0f..1f, { }, { }, { "${(it * 100).toInt()}%" }, modifier = Modifier.width(300.dp))
        }
        compose.onNodeWithContentDescription("Hardness dynamics").assertDoesNotExist()
    }

    @Test fun theWholeSwitchRowToggles() {
        var checked by mutableStateOf(false)
        compose.setContent { PropertySwitch("Pressure controls size", checked, { checked = it }) }
        compose.onNodeWithText("Pressure controls size").performClick()
        compose.waitForIdle()
        assertTrue(checked)
        compose.onNodeWithText("Pressure controls size").assertIsOn()
    }

    @Test fun aChoiceIsABoxedFieldThatOpensAMenu() {
        var selected by mutableIntStateOf(0)
        compose.setContent {
            Column { PropertyChoice("Curve", listOf("Linear", "Soft", "Hard"), selected, { selected = it }, Modifier.width(260.dp)) }
        }
        compose.onNodeWithContentDescription("Curve").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Linear"))
        compose.onNodeWithContentDescription("Curve").performClick()
        compose.onNodeWithText("Soft").performClick()
        compose.waitForIdle()
        assertEquals(1, selected)
        compose.onNodeWithText("Hard").assertDoesNotExist()
        compose.onNodeWithContentDescription("Curve").assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Soft"))
    }
}
