package app.inkloom.document

/**
 * One reversible pixel-filter publication over one or more layers (CSP 5.0 applies tonal
 * correction and filters to every selected layer). It applies to all of its layers or to none.
 * Neither preview nor cancellation enters page history.
 */
data class RasterLayerFilterEdit(val patches: List<Patch>) {
    /** One layer's pixels before and after the filter. */
    data class Patch(
        val layerId: String,
        val before: RasterTileSurfaceRef?,
        val beforeRotation: Int,
        val after: RasterTileSurfaceRef,
    )

    constructor(layerId: String, before: RasterTileSurfaceRef?, beforeRotation: Int, after: RasterTileSurfaceRef) :
        this(listOf(Patch(layerId, before, beforeRotation, after)))

    init {
        require(patches.isNotEmpty()) { "A filter edit needs at least one layer" }
        require(patches.map(Patch::layerId).distinct().size == patches.size) { "A layer can appear only once in a filter edit" }
    }

    val layerIds: List<String> get() = patches.map(Patch::layerId)

    fun apply(page: InkPage, undo: Boolean): InkPage? {
        val byId = patches.associateBy(Patch::layerId)
        val ready = patches.all { patch ->
            val layer = page.layers.firstOrNull { it.id == patch.layerId && it.isPaintSurfaceLayer() } ?: return@all false
            val expected = if (undo) patch.after else patch.before
            val expectedRotation = if (undo) 0 else patch.beforeRotation
            layer.rasterTileSurface == expected && layer.rasterRotationQuarterTurns == expectedRotation
        }
        if (!ready) return null
        return page.copy(layers = page.layers.map { layer ->
            val patch = byId[layer.id] ?: return@map layer
            layer.copy(
                rasterTileSurface = if (undo) patch.before else patch.after,
                rasterRotationQuarterTurns = if (undo) patch.beforeRotation else 0,
            )
        })
    }
}

/** The layers a filter runs on: the active layer plus any secondary selection, in page order. */
object RasterFilterTargets {
    enum class Rejection { LOCKED, HIDDEN, GENERATED, VECTOR, NOT_PIXELS }

    fun rejection(page: InkPage, layer: InkLayer): Rejection? = when {
        !layer.isPaintSurfaceLayer() -> Rejection.NOT_PIXELS
        LayerHierarchy.effectiveLocked(page.layers, layer) -> Rejection.LOCKED
        !LayerHierarchy.effectiveVisible(page.layers, layer) -> Rejection.HIDDEN
        layer.generator != null -> Rejection.GENERATED
        layer.vector != null -> Rejection.VECTOR
        else -> null
    }

    /**
     * With one layer requested it must be filterable; with several, the ones that cannot be
     * filtered (folders, hidden, locked, generated or vector layers) are left out.
     */
    fun resolve(page: InkPage, requested: Set<String>): Result<List<InkLayer>> {
        val layers = page.layers.filter { it.id in requested }
        if (layers.isEmpty()) return Result.failure(IllegalArgumentException("Choose an unlocked, visible pixel layer"))
        if (layers.size == 1) {
            val reason = rejection(page, layers.single()) ?: return Result.success(layers)
            return Result.failure(IllegalArgumentException(message(reason)))
        }
        val usable = layers.filter { rejection(page, it) == null }
        return if (usable.isEmpty()) Result.failure(IllegalArgumentException("None of the selected layers can be filtered"))
            else Result.success(usable)
    }

    fun message(reason: Rejection): String = when (reason) {
        Rejection.GENERATED -> "Rasterize this fill, gradient, tone or image layer before filtering it"
        Rejection.VECTOR -> "Rasterize this vector layer before filtering it"
        else -> "Choose an unlocked, visible pixel layer"
    }
}
