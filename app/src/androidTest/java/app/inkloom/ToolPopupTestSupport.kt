package app.inkloom

import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode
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

/**
 * Opens the current tool's pop-up from the context bar's tool chip or, where the context bar is
 * off, with a second tap on the current tool's rail button [railTool].
 */
internal fun ComposeTestRule.openToolPopup(railTool: String? = null) {
    if (onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isEmpty()) toolPopupOpener(railTool).performClick()
    waitForIdle()
    waitUntil(5_000) { onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isNotEmpty() }
}

/** Closes the tool pop-up with a second tap on the chip (or on [railTool]), as the user would. */
internal fun ComposeTestRule.closeToolPopup(railTool: String? = null) {
    if (onAllNodes(hasTestTag(ToolPopupTag)).fetchSemanticsNodes().isNotEmpty()) toolPopupOpener(railTool).performClick()
    waitForIdle()
}

private fun ComposeTestRule.toolPopupOpener(railTool: String?) =
    if (railTool == null) onNodeWithTag(ContextBarToolTag) else onNode(hasContentDescription(railTool) and hasClickAction())

/**
 * Scrolls the pop-up's sub tool list to [description]: the pop-up is one column, as CSP's, so the
 * lower sub tools are composed only once scrolled into view.
 */
internal fun ComposeTestRule.revealSubtool(description: String) {
    val lists = onAllNodes(hasScrollToNodeAction() and hasContentDescription("Subtool list") and hasAnyAncestor(hasTestTag(ToolPopupTag)))
    if (lists.fetchSemanticsNodes().isNotEmpty()) runCatching { lists.onFirst().performScrollToNode(hasContentDescription(description)) }
    waitForIdle()
}

/**
 * Picks the sub tool named [description] in the current tool's pop-up, then closes the pop-up so the
 * page is free to draw on: three actions, as in CSP's pop-up palettes.
 */
internal fun ComposeTestRule.pickSubtool(description: String, railTool: String? = null) {
    openToolPopup(railTool)
    revealSubtool(description)
    onNode(hasContentDescription(description)).performClick()
    waitForIdle()
    closeToolPopup(railTool)
}
