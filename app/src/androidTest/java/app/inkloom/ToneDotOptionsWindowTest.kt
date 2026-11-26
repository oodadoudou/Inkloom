package app.inkloom

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import app.inkloom.document.ToneDotShape
import app.inkloom.ui.ToneDotOptions
import app.inkloom.ui.ToneDotSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The tone dot choice lists every shape; screen dots get a position, noise a grain size. */
class ToneDotOptionsWindowTest {
    @get:Rule val compose = createComposeRule()

    private var settings by mutableStateOf(ToneDotSettings(ToneDotShape.CIRCLE, 0f, 0f, 1f))

    @Test fun everyShapeIsOfferedAndNoiseSwapsItsOptions() {
        compose.setContent { Column(Modifier.width(360.dp)) { ToneDotOptions(settings) { settings = it } } }
        compose.onNodeWithText("Position X").assertIsDisplayed()
        compose.onNodeWithText("Noise size").assertDoesNotExist()
        compose.onNodeWithContentDescription("Dot").performClick()
        listOf("Square", "Diamond", "Line", "Cross", "Ellipse", "Star", "Heart", "Flower", "Noise").forEach {
            compose.onNodeWithText(it).assertExists()
        }
        compose.onNodeWithText("Heart").performClick()
        compose.waitForIdle()
        assertEquals(ToneDotShape.HEART, settings.dot)
        compose.onNodeWithContentDescription("Dot").performClick()
        compose.onNodeWithText("Noise").performClick()
        compose.waitForIdle()
        assertEquals(ToneDotShape.NOISE, settings.dot)
        compose.onNodeWithText("Noise size").assertIsDisplayed()
        compose.onNodeWithText("Position X").assertDoesNotExist()
    }
}
