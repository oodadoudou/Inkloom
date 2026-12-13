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
import app.inkloom.ui.ToolPropertiesTag

/**
 * The drawing tools (Pen, Pencil, Brush, Airbrush, Decoration, Eraser, Blend) float no bar over the
 * canvas and open no pop-up: their size, opacity and switches live in the Tool property panel,
 * which every built-in workspace keeps open, and a second tap on the rail button shows the brush's
 * category in the Brushes panel. These helpers reach the settings the way a user does.
 */
internal fun ComposeTestRule.brushPopupOpen(): Boolean =
    onAllNodes(hasContentDescription("Size") and hasAnyAncestor(hasTestTag(ToolPropertiesTag))).fetchSemanticsNodes().isNotEmpty()

private fun ComposeTestRule.railTool(tool: String) = onAllNodes(hasContentDescription(tool) and hasClickAction()).onFirst()

/** Picks [tool] on the rail, then waits for its settings in Tool property. */
internal fun ComposeTestRule.openBrushPopup(tool: String = "Pen") {
    railTool(tool).performClick()
    waitForIdle()
    waitUntil(5_000) { brushPopupOpen() }
}

/** Nothing to close: Tool property stays docked. Kept so a test reads as the user's steps. */
internal fun ComposeTestRule.closeBrushPopup(@Suppress("UNUSED_PARAMETER") tool: String = "Pen") {
    waitForIdle()
}

/** A node in the Tool property panel. */
internal fun inBrushPopup(matcher: SemanticsMatcher): SemanticsMatcher = matcher and hasAnyAncestor(hasTestTag(ToolPropertiesTag))

/** The current tool's size as Tool property's Size bar shows it. */
internal fun ComposeTestRule.brushSizeInPopup(): Float =
    onNode(inBrushPopup(hasContentDescription("Size"))).fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current

/** Sets [tool]'s size to [px] from Tool property's Size bar. */
internal fun ComposeTestRule.setBrushSize(px: Float, tool: String = "Pen") {
    openBrushPopup(tool)
    onNode(inBrushPopup(hasContentDescription("Size"))).performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(px) }
    waitForIdle()
    closeBrushPopup(tool)
}

/** Turns a switch in [tool]'s Tool property, such as the pen's Vector magnet. */
internal fun ComposeTestRule.toggleInBrushPopup(description: String, tool: String = "Pen") {
    openBrushPopup(tool)
    onNode(inBrushPopup((hasContentDescription(description) or hasText(description)) and hasClickAction())).performScrollTo().performClick()
    waitForIdle()
    closeBrushPopup(tool)
}
