package app.inkloom.document

/**
 * The layers Delete removes: user layers and Layer 1, as in CSP. The paper and the comic page-number,
 * page-mark and story-information layers stay.
 */
object LayerDeletion {
    private val userRoles = setOf(LayerRole.CUSTOM, LayerRole.FOLDER, LayerRole.ADJUSTMENT)

    fun allowed(layer: InkLayer): Boolean = layer.role in userRoles || (layer.role == LayerRole.INK && layer.id == LayerIds.INK)

    /** Where content goes on [page] when no layer is named: Layer 1, else the first layer that takes paint. */
    fun defaultLayerId(page: InkPage): String =
        page.layers.firstOrNull { it.id == LayerIds.INK }?.id ?: page.layers.firstOrNull(InkLayer::isPaintSurfaceLayer)?.id ?: LayerIds.INK
}
