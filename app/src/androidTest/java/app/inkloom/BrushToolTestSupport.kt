package app.inkloom

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import app.inkloom.ui.BrushPopupTag

/**
 * The drawing tools (Pen, Pencil, Brush, Airbrush, Decoration, Eraser, Blend) float no bar over the
 * canvas, as in Clip Studio Paint: their size and opacity live in the pop-up a second tap on the
 * rail button opens. These helpers reach them the way a user does.
 */
internal fun ComposeTestRule.brushPopupOpen(): Boolean = onAllNodes(hasTestTag(BrushPopupTag)).fetchSemanticsNodes().isNotEmpty()

private fun ComposeTestRule.railTool(tool: String) = onAllNodes(hasContentDescription(tool) and hasClickAction()).onFirst()

/** Picks [tool] on the rail if needed, then opens its brush pop-up. */
internal fun ComposeTestRule.openBrushPopup(tool: String = "Pen") {
    if (brushPopupOpen()) return
    railTool(tool).performClick()
    waitForIdle()
    if (!brushPopupOpen()) railTool(tool).performClick()
    waitUntil(5_000) { brushPopupOpen() }
}

/** Closes the brush pop-up with another tap on [tool], as the user would. */
internal fun ComposeTestRule.closeBrushPopup(tool: String = "Pen") {
    if (brushPopupOpen()) railTool(tool).performClick()
    waitUntil(5_000) { !brushPopupOpen() }
}

/** A node inside the open brush pop-up. */
internal fun inBrushPopup(matcher: SemanticsMatcher): SemanticsMatcher = matcher and hasAnyAncestor(hasTestTag(BrushPopupTag))

/** The current tool's size as the pop-up's Size bar shows it. */
internal fun ComposeTestRule.brushSizeInPopup(): Float =
    onNode(inBrushPopup(hasContentDescription("Size"))).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

/** Sets [tool]'s size to [px] from its pop-up's Size bar, then closes the pop-up. */
internal fun ComposeTestRule.setBrushSize(px: Float, tool: String = "Pen") {
    openBrushPopup(tool)
    onNode(inBrushPopup(hasContentDescription("Size"))).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(px) }
    waitForIdle()
    closeBrushPopup(tool)
}

/** Turns a switch in [tool]'s pop-up, such as the pen's Vector magnet, then closes the pop-up. */
internal fun ComposeTestRule.toggleInBrushPopup(description: String, tool: String = "Pen") {
    openBrushPopup(tool)
    onNode(inBrushPopup((hasContentDescription(description) or hasText(description)) and hasClickAction())).performScrollTo().performClick()
    waitForIdle()
    closeBrushPopup(tool)
}
