package app.inkloom

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.inkloom.ui.ValueBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ValueBarWindowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun draggingAnywhereChangesTheValueAndATapTypesIt() {
        var value by mutableFloatStateOf(20f)
        var finished = 0
        compose.setContent {
            ValueBar("Size", value, 0f..100f, { value = it }, Modifier.width(300.dp), format = { "${it.toInt()} px" }, onChangeFinished = { finished++ })
        }
        compose.onNodeWithText("20 px").assertIsDisplayed()
        compose.onNodeWithContentDescription("Size").performTouchInput {
            down(Offset(width * .1f, height / 2f)); moveBy(Offset(width * .3f, 0f)); moveBy(Offset(width * .1f, 0f)); up()
        }
        compose.waitForIdle()
        assertTrue("dragging from the left end moved the value up: $value", value in 50f..65f)
        assertEquals(1, finished)
        compose.onNodeWithContentDescription("Size").performClick()
        compose.onNodeWithContentDescription("Size input").performTextReplacement("37")
        compose.onNodeWithContentDescription("Size input").performImeAction()
        compose.waitForIdle()
        assertEquals(37f, value)
        compose.onNodeWithText("37 px").assertIsDisplayed()
    }
}
