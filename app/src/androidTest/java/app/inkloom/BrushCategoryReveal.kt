package app.inkloom

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performScrollToNode

/**
 * Scrolls the brush category list (or the group tabs) to [label] when it names a category or group,
 * and the brush list to [label] when it names a brush: both lists are lazy and share their window
 * with Tool settings, so lower groups and brushes are not composed yet.
 */
fun revealBrushCategory(rule: SemanticsNodeInteractionsProvider, label: String) {
    val container = when {
        label == "Brush group tabs" || label.startsWith("Brush group actions") -> return
        label.startsWith("Brush category ") || label.startsWith("Brush group ") ->
            hasContentDescription("Brush categories") or hasContentDescription("Brush group tabs")
        label.startsWith("Brush preset ") -> hasContentDescription("Brush presets")
        else -> return
    }
    val containers = rule.onAllNodes(hasScrollToNodeAction() and container)
    if (containers.fetchSemanticsNodes().isEmpty()) return
    runCatching { containers.onFirst().performScrollToNode(hasContentDescription(label)) }
}
