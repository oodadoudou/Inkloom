package app.inkloom

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode

/**
 * Scrolls the brush category list (or the group tabs) to [label] when it names a category or group:
 * the list is lazy and shares its window with Tool settings, so lower groups are not composed yet.
 */
fun revealBrushCategory(rule: SemanticsNodeInteractionsProvider, label: String) {
    if (!label.startsWith("Brush category ") && !label.startsWith("Brush group ")) return
    if (label == "Brush group tabs" || label.startsWith("Brush group actions")) return
    val containers = rule.onAllNodes(hasScrollToNodeAction() and
        (hasContentDescription("Brush categories") or hasContentDescription("Brush group tabs")))
    if (containers.fetchSemanticsNodes().isEmpty()) return
    runCatching { containers.onFirst().performScrollToNode(hasContentDescription(label)) }
}
