package app.inkloom

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import app.inkloom.settings.BrushSizePresets
import app.inkloom.ui.ContextBar
import app.inkloom.ui.InkloomIcons
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The context bar's own sizes: add the current one, set a dot to it, remove a dot. */
class ContextBarSizePresetsWindowTest {
    @get:Rule val compose = createComposeRule()

    private var size by mutableFloatStateOf(9f)
    private var presets by mutableStateOf(BrushSizePresets.DEFAULT)

    private fun show(pixel: Boolean = false) = compose.setContent {
        ContextBar(InkloomIcons.Pen, "G Pen", {}, size, { size = it }, .8f, {}, {}, { _, _ -> }, {}, locked = false,
            pixelSizes = pixel, sizePresets = presets, onSizePresets = { presets = it })
    }

    @Test fun plusAddsTheCurrentSizeSortedAndHidesWhenItIsThere() {
        show()
        compose.onNodeWithContentDescription("Add current size").performClick()
        compose.waitForIdle()
        assertEquals(listOf(3f, 6f, 9f, 12f, 24f, 48f), presets)
        compose.onNodeWithContentDescription("Add current size").assertDoesNotExist()
        compose.onNodeWithContentDescription("Size 24 px").performClick()
        compose.waitForIdle()
        assertEquals(24f, size)
    }

    @Test fun longPressSetsADotToTheCurrentSizeOrRemovesIt() {
        show()
        compose.onNodeWithContentDescription("Size 12 px").performTouchInput { longClick() }
        compose.onNodeWithText("Set to current size").performClick()
        compose.waitForIdle()
        assertEquals(listOf(3f, 6f, 9f, 24f, 48f), presets)
        compose.onNodeWithContentDescription("Size 48 px").performTouchInput { longClick() }
        compose.onNodeWithText("Remove").performClick()
        compose.waitForIdle()
        assertEquals(listOf(3f, 6f, 9f, 24f), presets)
    }

    @Test fun theLastDotCannotBeRemovedAndPixelPagesAddWholePixels() {
        presets = listOf(4f)
        size = 2.6f
        show(pixel = true)
        compose.onNodeWithContentDescription("Size 4 px").performTouchInput { longClick() }
        compose.onNodeWithText("Remove").assertIsNotEnabled()
        compose.onNodeWithText("Set to current size").performClick()
        compose.waitForIdle()
        assertEquals(listOf(3f), presets)
    }
}
