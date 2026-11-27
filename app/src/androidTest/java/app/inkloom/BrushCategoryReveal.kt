package app.inkloom

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.BrushToolKind
import app.inkloom.settings.BrushToolKinds
import app.inkloom.ui.BrushPopupTag

/**
 * Scrolls the brush category list (or the group tabs) to [label] when it names a category or group,
 * and the brush list to [label] when it names a brush: both lists are lazy and share their window
 * with Tool settings, so lower groups and brushes are not composed yet.
 *
 * A drawing tool's brushes list only its own groups, as in Clip Studio Paint. When [label] is in
 * another tool's groups, this first picks that tool on the rail, as a user would ([showToolOf]).
 */
fun revealBrushCategory(rule: SemanticsNodeInteractionsProvider, label: String) {
    val container = when {
        label == "Brush group tabs" || label.startsWith("Brush group actions") -> return
        label.startsWith("Brush category ") || label.startsWith("Brush group ") ->
            hasContentDescription("Brush categories") or hasContentDescription("Brush group tabs")
        label.startsWith("Brush preset ") -> hasContentDescription("Brush presets")
        // The same lists in Chinese.
        label.startsWith("笔刷类别 ") || label.startsWith("笔刷分组 ") ->
            hasContentDescription("笔刷分类") or hasContentDescription("笔刷分组标签")
        label.startsWith("笔刷预设 ") -> hasContentDescription("笔刷预设列表")
        else -> return
    }
    scrollTo(rule, container, label)
    if (present(rule, label) || !browsing(rule)) return
    when {
        label.startsWith("Brush category ") -> showToolOf(rule, label.removePrefix("Brush category "))
        label.startsWith("Brush group ") -> showToolOf(rule, null)
        label.startsWith("Brush preset ") -> {
            val factory = SystemBrushCatalog.brushes.firstOrNull { it.name == label.removePrefix("Brush preset ") }
            showToolOf(rule, factory?.groupName)
            factory?.let { brush ->
                val category = "Brush category ${brush.groupName}"
                scrollTo(rule, hasContentDescription("Brush categories") or hasContentDescription("Brush group tabs"), category)
                rule.onAllNodes(hasContentDescription(category) and hasClickAction()).fetchSemanticsNodes().takeIf { it.isNotEmpty() }
                    ?.let { rule.onAllNodes(hasContentDescription(category) and hasClickAction()).onFirst().performClick() }
            }
        }
        else -> return
    }
    scrollTo(rule, container, label)
}

/** The rail button whose groups hold [category]; a factory category outside every tool, or any other name, the paint bucket's whole library. */
private fun railButtonFor(category: String?): String = when (category?.let(BrushToolKinds::ofCategory)) {
    BrushToolKind.PEN -> "Pen"
    BrushToolKind.PENCIL -> "Pencil"
    BrushToolKind.BRUSH -> "Brush"
    BrushToolKind.AIRBRUSH -> "Airbrush"
    BrushToolKind.DECORATION -> "Decoration"
    BrushToolKind.ERASER -> "Eraser"
    BrushToolKind.BLEND -> "Blend"
    null -> if (category.equals("Liquify", ignoreCase = true)) "Liquify" else "Paint bucket"
}

/**
 * Picks the rail tool whose brushes include [category]. A brush pop-up open before is opened again
 * for the new tool; a tool without brushes leaves the Brushes window listing every group.
 */
private fun showToolOf(rule: SemanticsNodeInteractionsProvider, category: String?) {
    val button = railButtonFor(category)
    val matcher = hasContentDescription(button) and hasClickAction()
    if (rule.onAllNodes(matcher).fetchSemanticsNodes().isEmpty()) return
    val popup = rule.onAllNodes(hasTestTag(BrushPopupTag)).fetchSemanticsNodes().isNotEmpty()
    rule.onAllNodes(matcher).onFirst().performClick()
    val kindButton = button !in setOf("Paint bucket", "Liquify")
    if (popup && kindButton && rule.onAllNodes(hasTestTag(BrushPopupTag)).fetchSemanticsNodes().isEmpty())
        rule.onAllNodes(matcher).onFirst().performClick()
}

private fun present(rule: SemanticsNodeInteractionsProvider, label: String) =
    rule.onAllNodes(hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()

/** Whether a brush list is on screen at all: the pop-up or the Brushes window. */
private fun browsing(rule: SemanticsNodeInteractionsProvider) =
    rule.onAllNodes(hasContentDescription("Brush presets") or hasContentDescription("Brush group tabs") or
        hasContentDescription("Brush categories")).fetchSemanticsNodes().isNotEmpty()

private fun scrollTo(rule: SemanticsNodeInteractionsProvider, container: androidx.compose.ui.test.SemanticsMatcher, label: String) {
    val containers = rule.onAllNodes(hasScrollToNodeAction() and container)
    if (containers.fetchSemanticsNodes().isEmpty()) return
    runCatching { containers.onFirst().performScrollToNode(hasContentDescription(label)) }
}
