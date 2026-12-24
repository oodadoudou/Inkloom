package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.PageGeometryEdit
import app.inkloom.document.RasterTileSurfaceRef
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.lang.ref.WeakReference

/**
 * Keeps the canvas on the right live surfaces while whole-page edits (an infinite canvas growing, a resize,
 * a rotation) go in, back and in again.
 *
 * Undo steps change the very surface their stroke was drawn on. A page edit gives its layers new surfaces, so
 * undoing it must bring back the old ones rather than read equal pixels into new ones: the steps before it would
 * then change surfaces nobody shows. And until the canvas is composed for the edited page, what is saved belongs
 * to that page already ([pageFor]), not to the one still composed. Main thread only.
 */
internal class PageSurfaceHandoff {
    private class Pending(val page: InkPage, val changed: Set<String>, val surfaces: Map<String, PixelTileSurface>) {
        val accepted = mutableMapOf<String, MutableList<Pair<RasterTileSurfaceRef, Int>>>()
    }

    private var runtime: RasterLayerSurfaceRuntime? = null
    private var pending: Pending? = null
    private val generations = mutableMapOf<String, Int>()

    /** Told which layers of the page have other pixels now. */
    var onHandedOver: (InkPage, Set<String>) -> Unit = { _, _ -> }

    /** Changes whenever a page edit replaced [layerId]'s pixels: what was being saved before is out of date. */
    fun generation(layerId: String): Int = generations[layerId] ?: 0

    /** The page as it is: [composed], or the edited one the canvas has yet to be composed for. */
    fun pageFor(composed: InkPage): InkPage = pending?.page?.takeIf { it.id == composed.id } ?: composed

    /** Runs [publish], which puts [edit] into the document (or takes it back), and hands its surfaces over. */
    fun apply(edit: PageGeometryEdit, undo: Boolean, publish: () -> Boolean): Boolean {
        val to = if (undo) edit.before else edit.after
        val changed = edit.replacedRasterLayers()
        val leaving = changed.mapNotNull { id -> live(id)?.let { id to WeakReference(it) } }.toMap()
        if (!publish()) return false
        if (changed.isEmpty()) return true
        val back = (if (undo) edit.liveBefore else edit.liveAfter).mapNotNull { (id, surface) -> surface.get()?.let { id to it } }.toMap()
        if (undo) edit.liveAfter = leaving else edit.liveBefore = leaving
        changed.forEach { generations[it] = generation(it) + 1 }
        pending = Pending(to, changed, back)
        onHandedOver(to, changed)
        return true
    }

    /** The canvas is composed for [page] with [runtime]: an edit waiting for that page is complete. */
    fun attach(runtime: RasterLayerSurfaceRuntime, page: InkPage) {
        this.runtime = runtime
        val waiting = pending ?: return
        if (page.id != waiting.page.id) { pending = null; return }
        if (!waiting.shownBy(page)) return
        pending = null
        waiting.surfaces.forEach { (id, surface) ->
            val layer = page.layers.firstOrNull { it.id == id } ?: return@forEach
            if (surface.logicalWidth == runtime.renderWidth) runtime.adopt(page, layer, surface)
        }
        waiting.accepted.forEach { (id, saved) -> saved.forEach { (reference, turns) -> runtime.acceptPublished(page, id, reference, turns) } }
    }

    /** A saved checkpoint of [layerId]'s live surface; see [RasterLayerSurfaceRuntime.acceptPublished]. */
    fun accept(page: InkPage, layerId: String, reference: RasterTileSurfaceRef, turns: Int) {
        val waiting = pending
        if (waiting != null && layerId in waiting.changed) waiting.accepted.getOrPut(layerId, ::mutableListOf).add(reference to turns.mod(4))
        else runtime?.acceptPublished(page, layerId, reference, turns)
    }

    /** What [expire] needs to drop only the edit that is waiting now. */
    fun waiting(): Any? = pending

    /** Gives up on an edit whose page never came to be composed (the document went on without it). */
    fun expire(waiting: Any?) { if (pending === waiting) pending = null }

    private fun live(layerId: String): PixelTileSurface? {
        val waiting = pending
        return if (waiting != null && layerId in waiting.changed) waiting.surfaces[layerId] else runtime?.retainedSurface(layerId)
    }

    private fun Pending.shownBy(composed: InkPage): Boolean =
        composed.width == page.width && composed.height == page.height && changed.all { id ->
            val expected = page.layers.firstOrNull { it.id == id }
            val shown = composed.layers.firstOrNull { it.id == id }
            if (expected == null || shown == null) expected == null && shown == null
            else (shown.rasterTileSurface == expected.rasterTileSurface &&
                shown.rasterRotationQuarterTurns.mod(4) == expected.rasterRotationQuarterTurns.mod(4)) ||
                accepted[id]?.any { it.first == shown.rasterTileSurface } == true
        }
}
