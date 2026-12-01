package app.inkloom.document

/** CSP's Layer > Delete layers (empty / hidden) and Hide all visible draft layers. */
object LayerBulkEdits {
    private val deletableRoles = setOf(LayerRole.CUSTOM, LayerRole.FOLDER, LayerRole.ADJUSTMENT)

    /**
     * Layers with nothing in them: no pixels, generator, vector lines, elements, mask, rulers or
     * other content, and folders with no layers inside. [rasterTiles] gives a layer's live tile
     * count, or null when its pixels are not loaded (such a layer with a surface counts as drawn).
     */
    fun emptyLayerIds(page: InkPage, rasterTiles: (String) -> Int?): Set<String> {
        val withElements = page.elements.mapTo(hashSetOf(), PageElement::layerId)
        val parents = page.layers.mapNotNullTo(hashSetOf(), InkLayer::parentId)
        return page.layers.filter { layer ->
            deletable(page.layers, layer) && layer.id !in withElements && when (layer.role) {
                LayerRole.FOLDER -> layer.id !in parents && layer.frame == null && layer.animation == null
                LayerRole.CUSTOM -> hasNoContent(layer) && pixelsEmpty(layer, rasterTiles(layer.id))
                else -> false
            }
        }.mapTo(linkedSetOf(), InkLayer::id)
    }

    /** Hidden layers that may be deleted, with everything inside hidden folders. */
    fun hiddenLayerIds(page: InkPage): Set<String> =
        page.layers.filter { !it.visible && deletable(page.layers, it) }.mapTo(linkedSetOf(), InkLayer::id)

    /** Hides every visible draft layer as one undoable visibility change; null when there are none. */
    fun hideDrafts(page: InkPage): LayerSoloVisibilityEdit? {
        val drafts = page.layers.filter { it.draft && it.visible }
        if (drafts.isEmpty()) return null
        val before = page.layers.associate { it.id to it.visible }
        val hidden = drafts.mapTo(hashSetOf(), InkLayer::id)
        val after = before.mapValues { (id, visible) -> if (id in hidden) false else visible }
        return LayerSoloVisibilityEdit(drafts.first().id, before, after, page.soloLayerId, page.soloLayerId,
            page.soloVisibilityBefore, page.soloVisibilityBefore, page.soloKeptLayerIds, page.soloKeptLayerIds)
    }

    /** A layer the Delete command could remove: an unlocked user layer whose contents are all user layers. */
    private fun deletable(layers: List<InkLayer>, layer: InkLayer): Boolean {
        if (layer.role !in deletableRoles || LayerHierarchy.effectiveLocked(layers, layer) || layer.frameBorderOf != null) return false
        return layers.filter { candidate -> LayerHierarchy.ancestors(layers, candidate).any { it.id == layer.id } }
            .all { it.role in deletableRoles && !it.locked }
    }

    private fun hasNoContent(layer: InkLayer): Boolean = layer.generator == null && layer.adjustment == null &&
        layer.vector?.strokes.isNullOrEmpty() && layer.mask == null && layer.rulers?.isEmpty != false &&
        layer.figure == null && layer.animation == null

    private fun pixelsEmpty(layer: InkLayer, tiles: Int?): Boolean = when {
        tiles != null -> tiles == 0
        else -> layer.rasterTileSurface == null
    }
}
