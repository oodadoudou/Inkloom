package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.LayerHierarchy
import app.inkloom.document.LayerRole
import app.inkloom.settings.ObjectSelectionMode

/**
 * CSP's Select area by dragging with Layer as its target: the rectangle selects the shown, unlocked
 * layers whose drawing it touches, as the Selection mode says.
 */
internal object ObjectAreaLayers {
    private val guide = ObjectFrameGuide()

    /** The layers of [page] drawn inside [rect] (left, top, right, bottom fractions of [view]), top first. */
    fun touched(view: InkCanvasView, page: InkPage, rect: FloatArray): List<String> {
        val w = view.width.coerceAtLeast(1); val h = view.height.coerceAtLeast(1)
        val l = minOf(rect[0], rect[2]) * w; val r = maxOf(rect[0], rect[2]) * w
        val t = minOf(rect[1], rect[3]) * h; val b = maxOf(rect[1], rect[3]) * h
        return page.layers.asReversed().filter { layer ->
            layer.role != LayerRole.BACKGROUND && layer.role != LayerRole.FOLDER &&
                LayerHierarchy.effectiveVisible(page.layers, layer) && !LayerHierarchy.effectiveLocked(page.layers, layer)
        }.filter { layer ->
            guide.bounds(listOf(layer.id), view::rasterTileSurfaceFor, w, h)?.let { box -> box[0] <= r && box[2] >= l && box[1] <= b && box[3] >= t } == true
        }.map { it.id }
    }

    /** The layers selected after the drag: [before] changed by [hit] as [mode] says. */
    fun selected(mode: ObjectSelectionMode, before: Set<String>, hit: List<String>, adding: Boolean): List<String> {
        val next = mode.applied(before, hit.toSet(), adding)
        return hit.filter { it in next } + before.filter { it in next && it !in hit }
    }
}
