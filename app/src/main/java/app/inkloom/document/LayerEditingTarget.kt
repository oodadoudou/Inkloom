package app.inkloom.document

/** Selection is independent of whether the selected node accepts paint. Never redirect an edit. */
object LayerEditingTarget {
    enum class Rejection { MISSING, FOLDER, ADJUSTMENT, BACKGROUND, LOCKED, HIDDEN, GENERATED, VECTOR, FIGURE }

    fun rejection(layers: List<InkLayer>, layerId: String): Rejection? {
        val layer = layers.firstOrNull { it.id == layerId } ?: return Rejection.MISSING
        return when {
            layer.role == LayerRole.FOLDER -> Rejection.FOLDER
            layer.role == LayerRole.ADJUSTMENT -> Rejection.ADJUSTMENT
            layer.role == LayerRole.BACKGROUND -> Rejection.BACKGROUND
            LayerHierarchy.effectiveLocked(layers, layer) -> Rejection.LOCKED
            !LayerHierarchy.effectiveVisible(layers, layer) -> Rejection.HIDDEN
            // As in CSP, fill, gradient and tone layers are edited by their settings or mask.
            layer.generator != null -> Rejection.GENERATED
            // 3D layers are edited by posing the figure; rasterize them to paint.
            layer.figure != null -> Rejection.FIGURE
            // Vector layers take the pen and the vector eraser; pixel-only tools refuse them.
            layer.vector != null -> Rejection.VECTOR
            else -> null
        }
    }

    /**
     * Free transform, mesh and puppet warp and Move layer: as CSP, a folder takes them, and every layer inside goes with it;
     * other layers as [rejection], vector layers included.
     */
    fun transformRejection(layers: List<InkLayer>, layerId: String): Rejection? {
        val layer = layers.firstOrNull { it.id == layerId } ?: return Rejection.MISSING
        if (layer.role != LayerRole.FOLDER) return rejection(layers, layerId).takeUnless { it == Rejection.VECTOR }
        return when {
            LayerHierarchy.effectiveLocked(layers, layer) -> Rejection.LOCKED
            !LayerHierarchy.effectiveVisible(layers, layer) -> Rejection.HIDDEN
            else -> null
        }
    }

    /** A folder mask is paintable; folder content itself remains a structural target. */
    fun maskRejection(layers: List<InkLayer>, layerId: String): Rejection? {
        val layer = layers.firstOrNull { it.id == layerId } ?: return Rejection.MISSING
        return when {
            layer.role == LayerRole.BACKGROUND -> Rejection.BACKGROUND
            LayerHierarchy.effectiveLocked(layers, layer) -> Rejection.LOCKED
            !LayerHierarchy.effectiveVisible(layers, layer) -> Rejection.HIDDEN
            else -> null
        }
    }

    /** Only a removed node may change the selection without an explicit user selection. */
    fun retainSelection(layers: List<InkLayer>, selectedId: String): String =
        selectedId.takeIf { id -> layers.any { it.id == id } }
            ?: layers.firstOrNull { it.id == LayerIds.INK }?.id
            ?: layers.firstOrNull(InkLayer::isPaintSurfaceLayer)?.id
            ?: layers.firstOrNull()?.id.orEmpty()
}
