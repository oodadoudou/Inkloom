package app.inkloom

import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import app.inkloom.ui.ContextBarToolTag
import app.inkloom.ui.ToolPopupTag

/**
 * The selection sub tools, by the names the old selection bar gave them. They now sit in the
 * selection tool's pop-up, which the context bar's tool chip opens.
 */
internal val SelectionSubtoolNames = setOf("Magic wand selection", "Lasso selection", "Rectangle selection", "Ellipse selection",
    "Selection pen", "Smart border selection", "Polyline selection", "Shrink selection", "Object tool")

/** Opens the current tool's pop-up from the context bar's tool chip. */
internal fun ComposeTestRule.openToolPopup() {
    if (onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isEmpty()) onNodeWithTag(ContextBarToolTag).performClick()
    waitForIdle()
    waitUntil(5_000) { onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isNotEmpty() }
}

/** Closes the tool pop-up with a second tap on the chip, as the user would. */
internal fun ComposeTestRule.closeToolPopup() {
    if (onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isNotEmpty()) onNodeWithTag(ContextBarToolTag).performClick()
    waitForIdle()
}

/**
 * Picks the sub tool named [description] in the current tool's pop-up, then closes the pop-up so the
 * page is free to draw on: three actions, as in CSP's pop-up palettes.
 */
internal fun ComposeTestRule.pickSubtool(description: String) {
    openToolPopup()
    onNode(hasContentDescription(description)).performClick()
    waitForIdle()
    closeToolPopup()
}
