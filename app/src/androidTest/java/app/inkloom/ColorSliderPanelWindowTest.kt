package app.inkloom

import android.content.Context
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.inkloom.ui.ColorSliderPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The Color Slider palette: tabs, gradient sliders, typed values and the hex field stay in sync with the colour. */
class ColorSliderPanelWindowTest {
    @get:Rule val compose = createComposeRule()

    private var color by mutableIntStateOf(0xFF3366CC.toInt())
    private val previews = mutableListOf<Int>()
    private val commits = mutableListOf<Int>()

    @Before fun resetMode() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("inkloom_color_palette", Context.MODE_PRIVATE)
            .edit().remove("sliderMode").commit()
    }

    private fun show() = compose.setContent {
        ColorSliderPanel(color, { previews += it }, { commits += it; color = it }, Modifier.width(300.dp))
    }

    @Test fun typedRgbValueCommitsTheColour() {
        show()
        compose.onNodeWithContentDescription("R value").assertTextEquals("51")
        compose.onNodeWithContentDescription("R value").performTextReplacement("255")
        compose.onNodeWithContentDescription("R value").performImeAction()
        compose.waitForIdle()
        assertEquals(0xFFFF66CC.toInt(), commits.last())
        compose.onNodeWithContentDescription("Hex").assertTextEquals("FF66CC")
    }

    @Test fun tabsSwitchBetweenTheFourSliderSets() {
        show()
        compose.onNodeWithText("CMYK").performClick()
        listOf("C", "M", "Y", "K").forEach { compose.onNodeWithContentDescription("$it slider").assertExists() }
        compose.onNodeWithContentDescription("R slider").assertDoesNotExist()
        compose.onNodeWithText("Lab").performClick()
        listOf("L", "a", "b").forEach { compose.onNodeWithContentDescription("$it slider").assertExists() }
        compose.onNodeWithText("HSV").performClick()
        compose.onNodeWithContentDescription("H value").assertTextEquals("220")
        compose.onNodeWithText("HSV").assertIsSelected()
    }

    @Test fun slidersCommitOnceAndFollowOutsideChanges() {
        show()
        compose.onNodeWithText("HSV").performClick()
        compose.onNodeWithContentDescription("V slider").performSemanticsAction(SemanticsActions.SetProgress) { it(100f) }
        compose.waitForIdle()
        assertEquals(1, commits.size)
        val c = commits.last()
        assertEquals("full value", 255, maxOf(c ushr 16 and 255, c ushr 8 and 255, c and 255))
        color = 0xFF000000.toInt()
        compose.waitForIdle()
        compose.onNodeWithContentDescription("V value").assertTextEquals("0")
        compose.onNodeWithContentDescription("Hex").assertTextEquals("000000")
    }

    @Test fun dragsPreviewThenCommitAndHexIsTyped() {
        show()
        compose.onNodeWithContentDescription("G slider").performTouchInput { down(centerLeft); moveTo(center); moveTo(centerRight); up() }
        compose.waitForIdle()
        assertTrue(previews.isNotEmpty())
        assertEquals(1, commits.size)
        assertEquals(255, commits.last() ushr 8 and 255)
        compose.onNodeWithContentDescription("Hex").performTextReplacement("#102030")
        compose.onNodeWithContentDescription("Hex").performImeAction()
        compose.waitForIdle()
        assertEquals(0xFF102030.toInt(), commits.last())
        compose.onNodeWithContentDescription("B value").assertTextEquals("48")
    }
}
