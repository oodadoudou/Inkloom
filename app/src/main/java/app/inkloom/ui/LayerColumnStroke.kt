package app.inkloom.ui

import androidx.compose.ui.geometry.Rect
import app.inkloom.document.InkLayer
import app.inkloom.document.LayerHierarchy

/**
 * One pen stroke down the eye or select column, as in CSP: the row it starts on flips, and every
 * row it crosses after that is set the same way, once, however often the pen passes it.
 */
internal class LayerSwitchStroke(private val isOn: (String) -> Boolean, private val set: (String, Boolean) -> Unit) {
    private var target: Boolean? = null
    private val crossed = hashSetOf<String>()

    fun cross(id: String) {
        if (!crossed.add(id)) return
        val on = isOn(id)
        val goal = target ?: (!on).also { target = it }
        if (on != goal) set(id, goal)
    }

    companion object {
        /** The rows a move from [fromY] to [toY] passes over, in the order the pen meets them; a fast move skips none. */
        fun rowsBetween(rows: Map<String, Rect>, fromY: Float, toY: Float): List<String> {
            val low = minOf(fromY, toY)
            val high = maxOf(fromY, toY)
            val hit = rows.entries.filter { (_, bounds) -> bounds.bottom > low && bounds.top <= high }
            return (if (toY >= fromY) hit.sortedBy { it.value.top } else hit.sortedByDescending { it.value.top }).map { it.key }
        }
    }
}

/** The commands of the eye column's menu, CSP's "Advanced visibility settings". */
internal enum class LayerVisibilityAction { TOGGLE, SHOW_WITH_PARENTS, SHOW_OTHERS, HIDE_OTHERS }

internal object LayerVisibilityMenu {
    /** The layers whose visibility [action] on [layerId] switches. */
    fun toggled(layers: List<InkLayer>, layerId: String, action: LayerVisibilityAction): List<String> {
        val layer = layers.firstOrNull { it.id == layerId } ?: return emptyList()
        return when (action) {
            LayerVisibilityAction.TOGGLE -> listOf(layerId)
            LayerVisibilityAction.SHOW_WITH_PARENTS ->
                (listOf(layer) + LayerHierarchy.ancestors(layers, layer)).filterNot(InkLayer::visible).map(InkLayer::id)
            LayerVisibilityAction.SHOW_OTHERS -> layers.filter { it.id != layerId && !it.visible }.map(InkLayer::id)
            LayerVisibilityAction.HIDE_OTHERS -> layers.filter { it.id != layerId && it.visible }.map(InkLayer::id)
        }
    }
}
