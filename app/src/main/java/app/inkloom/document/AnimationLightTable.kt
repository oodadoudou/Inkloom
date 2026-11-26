package app.inkloom.document

import kotlinx.serialization.Serializable

/**
 * CSP's light table for an animation folder: the drawings in [layerIds] (cels or any other layer)
 * show at [opacity] under whichever cel is being drawn, in their own colours. [shown] turns them off
 * without forgetting what is pinned.
 */
@Serializable
data class LightTable(val layerIds: List<String> = emptyList(), val opacity: Float = DEFAULT_OPACITY, val shown: Boolean = true) {
    /** [layerId] pinned, or unpinned when it already is. */
    fun toggled(layerId: String): LightTable =
        copy(layerIds = if (layerId in layerIds) layerIds - layerId else layerIds + layerId)

    companion object {
        const val DEFAULT_OPACITY = .3f
        const val MIN_OPACITY = .05f
    }
}

object AnimationLightTable {
    /**
     * The pinned drawings of every visible animation folder, by layer id, skipping [taken] (already onion
     * skin), the cel being drawn, and layers that already show. A pinned layer inside a hidden folder
     * other than its own animation folder stays hidden.
     */
    fun cels(layers: List<InkLayer>, taken: Set<String> = emptySet()): Map<String, OnionSkinCel> = buildMap {
        layers.forEach { folder ->
            val animation = folder.animation ?: return@forEach
            val table = animation.lightTable
            if (!table.shown || table.layerIds.isEmpty() || !LayerHierarchy.effectiveVisible(layers, folder)) return@forEach
            val opacity = table.opacity.takeIf { it.isFinite() }?.coerceIn(LightTable.MIN_OPACITY, 1f) ?: return@forEach
            val cels = animation.cels.mapTo(hashSetOf()) { it.layerId }
            table.layerIds.forEach { id ->
                if (id == animation.current || id in taken || id in this) return@forEach
                val layer = layers.firstOrNull { it.id == id } ?: return@forEach
                if (!pinnable(layer)) return@forEach
                if (LayerHierarchy.effectiveVisible(layers, layer)) return@forEach
                val parent = layer.parentId?.let { p -> layers.firstOrNull { it.id == p } }
                // A cel is hidden by the timeline, so its own visibility does not count; another layer must sit in a shown folder.
                if (id !in cels && parent != null && !LayerHierarchy.effectiveVisible(layers, parent)) return@forEach
                put(id, OnionSkinCel(opacity * layer.opacity, null))
            }
        }
    }

    /** [layerId] pinned to or unpinned from the light table of [folderId]. */
    fun toggle(page: InkPage, folderId: String, layerId: String): InkPage =
        AnimationEdits.update(page, folderId) { it.copy(lightTable = it.lightTable.toggled(layerId)) }

    /** The layers that can be pinned: drawings on the page, not folders, the background or adjustments. */
    fun candidates(page: InkPage): List<InkLayer> =
        page.layers.filter(::pinnable)

    private fun pinnable(layer: InkLayer) = layer.role !in setOf(LayerRole.FOLDER, LayerRole.BACKGROUND, LayerRole.ADJUSTMENT)
}
