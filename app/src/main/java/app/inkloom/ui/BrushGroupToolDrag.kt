package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import app.inkloom.settings.BrushToolKind

/**
 * A brush group lifted from its tab and carried to a drawing tool's rail button, as in Clip Studio
 * Paint, where a group dropped on a tool becomes that tool's. Points and bounds are screen pixels:
 * the tabs may be in the pop-up's window and the rail in the editor's.
 */
internal object BrushGroupToolDrag {
    var group by mutableStateOf<String?>(null)
        private set
    private var point by mutableStateOf<Offset?>(null)
    private val targets = mutableStateMapOf<BrushToolKind, Rect>()

    /** The tool button under the lifted group, or null. */
    val hovered: BrushToolKind?
        get() = point?.let { p -> targets.entries.firstOrNull { it.value.contains(p) }?.key }

    fun register(kind: BrushToolKind, bounds: Rect) {
        if (targets[kind] != bounds) targets[kind] = bounds
    }

    fun unregister(kind: BrushToolKind) {
        targets.remove(kind)
    }

    fun move(path: String, at: Offset) {
        group = path
        point = at
    }

    /** Ends the drag: the group and the tool it was dropped on, or null when it landed elsewhere. */
    fun drop(): Pair<String, BrushToolKind>? {
        val result = group?.let { path -> hovered?.let { path to it } }
        cancel()
        return result
    }

    fun cancel() {
        group = null
        point = null
    }
}
