package app.inkloom

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.ui.BrushTreeTag
import app.inkloom.ui.FactoryBrushGroups

/** A node inside the brushes panel's tree. */
internal fun inBrushTree(matcher: SemanticsMatcher): SemanticsMatcher = matcher and hasAnyAncestor(hasTestTag(BrushTreeTag))

internal fun brushTreeShown(rule: SemanticsNodeInteractionsProvider) =
    rule.onAllNodes(hasTestTag(BrushTreeTag)).fetchSemanticsNodes().isNotEmpty()

/** Opens the Brushes panel from its button when it is closed. */
internal fun openBrushTree(rule: SemanticsNodeInteractionsProvider) {
    if (brushTreeShown(rule)) return
    val button = rule.onAllNodes((hasContentDescription("Brushes") or hasContentDescription("笔刷")) and hasClickAction())
    if (button.fetchSemanticsNodes().isNotEmpty()) button.onFirst().performClick()
}

/** Shows the tab named [tab] ("Basic", "My brushes" or one the user made). */
internal fun showBrushTab(rule: SemanticsNodeInteractionsProvider, tab: String) {
    val node = rule.onAllNodes(inBrushTree(hasContentDescription(tab)) and hasClickAction())
    if (node.fetchSemanticsNodes().isNotEmpty()) node.onFirst().performClick()
}

/**
 * Brings a category header ("Brush category Pen") or a brush tile ("Brush preset G Pen") of the
 * brushes panel's tree into view: opens the panel, shows the tab that holds it (Basic for the
 * factory brushes and groups, My brushes otherwise) and scrolls the tree to it. The tree is lazy,
 * so lower categories and brushes are not composed until then.
 */
fun revealBrushCategory(rule: SemanticsNodeInteractionsProvider, label: String) {
    val (factory, english) = when {
        label.startsWith("Brush category ") -> label.removePrefix("Brush category ").let { name ->
            FactoryBrushGroups.any { it.equals(name, ignoreCase = true) } to true }
        label.startsWith("Brush preset ") -> label.removePrefix("Brush preset ").let { name ->
            SystemBrushCatalog.brushes.any { it.name == name } to true }
        label.startsWith("笔刷类别 ") -> label.removePrefix("笔刷类别 ").let { name ->
            FactoryBrushGroups.any { app.inkloom.ui.factoryGroupLabel(it, app.inkloom.settings.UiLanguage.SIMPLIFIED_CHINESE) == name } to false }
        label.startsWith("笔刷预设 ") -> label.removePrefix("笔刷预设 ").let { name ->
            SystemBrushCatalog.brushes.any { it.name == name } to false }
        else -> return
    }
    openBrushTree(rule)
    showBrushTab(rule, when {
        factory && english -> "Basic"; factory -> "基本"; english -> "My brushes"; else -> "我的笔刷"
    })
    val grid = rule.onAllNodes(inBrushTree(hasScrollToNodeAction()))
    if (grid.fetchSemanticsNodes().isEmpty()) return
    runCatching { grid.onFirst().performScrollToNode(hasContentDescription(label)) }
}
