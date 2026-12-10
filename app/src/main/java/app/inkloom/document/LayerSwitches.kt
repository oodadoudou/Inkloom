package app.inkloom.document

import app.inkloom.engine.v5.raster.DryBlend

/**
 * The layer palette's switches that change one flag of a page's layer in place. Clipping and the
 * selection source have their own undoable edits ([LayerClippingEdit], [LayerReferenceFlagEdit]).
 */
object LayerSwitches {
    /**
     * Lock transparent pixels: paint lands only where the layer already has some. Turning it on
     * records the layer's objects at that moment, so objects added later are held to their shape.
     * Only layers that hold paint can be locked this way.
     */
    fun toggleAlphaLock(page: InkPage, layerId: String): InkPage {
        val existingContentIds = page.elements.filter { it.layerId == layerId }.map(PageElement::id)
        return page.copy(layers = page.layers.map { layer ->
            if (layer.id != layerId || !layer.isPaintSurfaceLayer()) layer
            else if (layer.alphaLock) layer.copy(alphaLock = false, alphaLockBaseContentIds = emptyList())
            else layer.copy(alphaLock = true, alphaLockBaseContentIds = existingContentIds)
        })
    }

    /**
     * How a brush stroke lands on a layer: over its pixels, or, with transparent pixels locked,
     * only on the pixels it already has. Null: an erasing stroke on a locked layer, which would
     * change the transparency the lock keeps, is refused.
     */
    fun strokeBlend(erase: Boolean, alphaLocked: Boolean): DryBlend? = when {
        erase && alphaLocked -> null
        erase -> DryBlend.DESTINATION_OUT
        alphaLocked -> DryBlend.SOURCE_ATOP
        else -> DryBlend.SOURCE_OVER
    }

    /** Opens or closes a folder in the layer list; other layers are left alone. */
    fun toggleFolderCollapsed(page: InkPage, folderId: String): InkPage =
        page.copy(layers = page.layers.map { if (it.id == folderId && it.role == LayerRole.FOLDER) it.copy(collapsed = !it.collapsed) else it })

    /** The layers a tool reads when it refers to reference layers: those flagged, and everything in a flagged folder. */
    fun selectionSources(layers: List<InkLayer>): Set<String> =
        layers.filter { LayerHierarchy.effectiveReference(layers, it) }.mapTo(linkedSetOf(), InkLayer::id)
}
