package app.inkloom

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.inkloom.engine.v5.history.HistoryList
import app.inkloom.engine.v5.history.HistoryStep
import app.inkloom.settings.UiLanguage
import app.inkloom.ui.HistoryPanel
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Window > History: named steps, the current one marked, and a tap jumps to a step. */
class HistoryPanelWindowTest {
    @get:Rule val compose = createComposeRule()

    private var history by mutableStateOf(HistoryList(listOf(HistoryStep.STROKE, HistoryStep.FILL, HistoryStep.ERASE), 2))
    private val jumps = mutableListOf<Int>()

    private fun show(language: UiLanguage = UiLanguage.ENGLISH) = compose.setContent {
        HistoryPanel(history, language, onJump = { jumps += it; history = history.copy(position = it) }, Modifier.size(220.dp, 360.dp))
    }

    @Test fun stepsAreNamedAndTheLastAppliedOneIsSelected() {
        show()
        compose.onNodeWithText("Opened").assertExists()
        compose.onNodeWithText("Draw").assertExists()
        compose.onNodeWithText("Fill").assertExists()
        compose.onNodeWithText("Erase").assertExists()
        compose.onNodeWithContentDescription("History 2").assertIsSelected()
        compose.onNodeWithContentDescription("History 3").assertIsNotSelected()
    }

    @Test fun tappingAStepJumpsToIt() {
        show()
        compose.onNodeWithContentDescription("History 0").performClick()
        compose.waitForIdle()
        assertEquals(listOf(0), jumps)
        compose.onNodeWithContentDescription("History 0").assertIsSelected()
        compose.onNodeWithContentDescription("History 3").performClick()
        compose.waitForIdle()
        assertEquals(listOf(0, 3), jumps)
    }

    @Test fun chineseNames() {
        show(UiLanguage.SIMPLIFIED_CHINESE)
        compose.onNodeWithText("打开时").assertExists()
        compose.onNodeWithText("绘制").assertExists()
        compose.onNodeWithText("填充").assertExists()
    }
}
