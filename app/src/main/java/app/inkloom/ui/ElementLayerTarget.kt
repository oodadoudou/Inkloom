package app.inkloom.ui

import app.inkloom.document.InkPage
import app.inkloom.document.LayerEditingTarget
import app.inkloom.document.LayerHierarchy

/** Whether a new object (text, balloon, note, link) can go on a layer, as the tools that make them ask. */
internal object ElementLayerTarget {
    /** Why an object cannot go on [layerId] of [page]: the layer is gone, or it or a folder it is in is locked or hidden. */
    fun refusal(page: InkPage, layerId: String): LayerEditingTarget.Rejection? {
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return LayerEditingTarget.Rejection.MISSING
        return when {
            LayerHierarchy.effectiveLocked(page.layers, layer) -> LayerEditingTarget.Rejection.LOCKED
            !LayerHierarchy.effectiveVisible(page.layers, layer) -> LayerEditingTarget.Rejection.HIDDEN
            else -> null
        }
    }
}
