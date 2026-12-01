package app.inkloom.document

/** A creation patch changes one node and, if needed, expands its parent. It never restores a page snapshot. */
data class LayerInsertionEdit(
    val layer: InkLayer,
    val previousTargetId: String,
    val belowSiblingId: String?,
    val expandedParentId: String?,
    /** CSP's Add cel to frame when adding layer: what the new layer does to its animation folder's timeline. */
    val adoption: AnimationAdoption? = null,
) {
    fun apply(page: InkPage, undo: Boolean = false): InkPage? {
        if (undo) {
            val page = adoption?.apply(page, undo = true) ?: page
            val current = page.layers.firstOrNull { it.id == layer.id } ?: return null
            // The host verifies the live raster is empty after awaiting paint publication.
            // Object and child ownership must also be empty before removing the node.
            // A mask created with the layer (from the active selection) belongs to this edit.
            if (current.mask != layer.mask ||
                page.elements.any { it.layerId == layer.id } || page.layers.any { it.parentId == layer.id }) return null
            return page.copy(layers = page.layers.filterNot { it.id == layer.id }.map {
                if (it.id == expandedParentId) it.copy(collapsed = true) else it
            })
        }
        if (page.layers.any { it.id == layer.id }) return null
        val parent = layer.parentId?.let { id -> page.layers.firstOrNull { it.id == id && it.role == LayerRole.FOLDER } ?: return null }
        if (parent != null && LayerHierarchy.effectiveLocked(page.layers, parent)) return null
        val below = belowSiblingId?.let { id -> page.layers.firstOrNull { it.id == id && it.parentId == layer.parentId } ?: return null }
        val position = if (below != null) page.layers.indexOf(below) + 1
            else if (parent != null) page.layers.indexOf(parent) + 1 else 0
        val inserted = page.copy(layers = page.layers.map {
            if (it.id == expandedParentId) it.copy(collapsed = false) else it
        }.toMutableList().apply { add(position, layer) })
        return adoption?.apply(inserted, undo = false) ?: inserted
    }

    companion object {
        fun create(page: InkPage, targetId: String, folder: Boolean, id: String = java.util.UUID.randomUUID().toString(),
            adjustment: LayerAdjustment? = null, vector: Boolean = false,
            /** CSP's Use Through blending mode for new layer folders. */
            throughFolder: Boolean = false,
            /** CSP's Add cel to frame when adding layer. */
            addCel: Boolean = true): LayerInsertionEdit? {
            if ((folder || vector) && adjustment != null || folder && vector) return null
            val target = page.layers.firstOrNull { it.id == targetId } ?: return null
            val parentId = if (target.role == LayerRole.FOLDER) target.id else target.parentId
            val parent = parentId?.let { parent -> page.layers.firstOrNull { it.id == parent && it.role == LayerRole.FOLDER } ?: return null }
            if (parent != null && LayerHierarchy.effectiveLocked(page.layers, parent)) return null
            val role = when {
                folder -> LayerRole.FOLDER
                adjustment != null -> LayerRole.ADJUSTMENT
                else -> LayerRole.CUSTOM
            }
            val prefix = when (role) {
                LayerRole.FOLDER -> "Folder"
                LayerRole.ADJUSTMENT -> "Adjustment"
                else -> if (vector) "Vector" else "Layer"
            }
            val names = page.layers.mapTo(hashSetOf()) { it.name }
            var suffix = 1
            while ("$prefix $suffix" in names) suffix++
            val created = InkLayer(id = id, name = "$prefix $suffix", role = role, parentId = parentId,
                adjustment = adjustment, vector = if (vector) VectorLayerContent() else null, passThrough = folder && throughFolder)
            val below = if (target.role == LayerRole.FOLDER) page.layers.lastOrNull { it.parentId == target.id }?.id else target.id
            val edit = LayerInsertionEdit(created, targetId, below, parent?.takeIf { it.collapsed }?.id)
            if (!addCel) return edit
            return edit.apply(page)?.let { inserted -> edit.copy(adoption = AnimationAdoption.of(inserted, created.id)) } ?: edit
        }
    }
}
