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
     * change the transparency the lock keeps, is refused, unless the user lets the eraser through ([eraseLocked]).
     */
    fun strokeBlend(erase: Boolean, alphaLocked: Boolean, eraseLocked: Boolean = false): DryBlend? = when {
        erase && alphaLocked && !eraseLocked -> null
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

    /** Watercolor edge from the layer palette when first switched on: 10 px at half strength. */
    val WATERCOLOR_EDGE = edgeAt(10f, .5f, LayerBorderEffect.Watercolor())

    /**
     * The palette's two settings in the edge's own terms: [strength] darkens the rim by itself and
     * thins the inside by half of it, so the rim stands out on dark and translucent paint as well.
     */
    private fun edgeAt(widthPx: Float, strength: Float, base: LayerBorderEffect.Watercolor): LayerBorderEffect.Watercolor {
        val amount = strength.coerceIn(0f, 1f)
        return base.copy(rangePx = widthPx.coerceIn(1f, LayerPropertyEffects.MAX_BORDER_PX), darkness = amount,
            opacity = 1f - amount / 2f, blurPx = 0f)
    }

    /** Texture on or off; on starts at half strength and the paper's own scale. */
    fun toggleTexture(effects: LayerPropertyEffects): LayerPropertyEffects =
        effects.copy(paper = if (effects.paper == null) LayerPaperTexture() else null)

    /** Watercolor edge on or off; turning it on replaces an outline edge, which shares the border slot. */
    fun toggleWatercolorEdge(effects: LayerPropertyEffects): LayerPropertyEffects =
        effects.copy(border = if (effects.border is LayerBorderEffect.Watercolor) null else WATERCOLOR_EDGE)

    /** Texture at [strength] (0–1), [scalePercent] and [granulation] (0–1), kept in their ranges. */
    fun texture(effects: LayerPropertyEffects, strength: Float, scalePercent: Float,
                granulation: Float = effects.paper?.granulation ?: 0f): LayerPropertyEffects =
        effects.copy(paper = LayerPaperTexture(strength.coerceIn(0f, 1f),
            scalePercent.coerceIn(LayerPaperTexture.MIN_SCALE, LayerPaperTexture.MAX_SCALE), granulation.coerceIn(0f, 1f)))

    /** Watercolor edge [widthPx] wide (page pixels) at [strength] (0–1). */
    fun watercolorEdge(effects: LayerPropertyEffects, widthPx: Float, strength: Float): LayerPropertyEffects =
        effects.copy(border = edgeAt(widthPx, strength, (effects.border as? LayerBorderEffect.Watercolor) ?: WATERCOLOR_EDGE))

    /** Whether the watercolor edge deepens the paint's own colour instead of darkening it with black. */
    fun toggleVividEdge(effects: LayerPropertyEffects): LayerPropertyEffects =
        effects.copy(border = (effects.border as? LayerBorderEffect.Watercolor)?.let { it.copy(vivid = !it.vivid) } ?: effects.border)
}
