package app.inkloom.document

/**
 * What CSP's New layer and Convert layer dialogs set on a layer: its name, its expression colour
 * (null is colour) and its blending mode.
 */
data class LayerStyle(val name: String, val expression: LayerExpressionMode?, val blend: LayerBlendMode = LayerBlendMode.NORMAL) {
    fun applied(layer: InkLayer): InkLayer = layer.copy(
        name = name.trim().take(MAX_NAME).ifBlank { layer.name },
        blendMode = blend,
        expressionColor = if (layer.role == LayerRole.FOLDER) layer.expressionColor else expression?.let { mode ->
            layer.expressionColor?.takeIf { it.mode == mode } ?: LayerExpressionColor(mode)
        },
    )

    companion object {
        const val MAX_NAME = 120
    }
}

object LayerConvert {
    /**
     * CSP's Convert layer to a raster layer: [layerId] takes [style]; with [keepOriginal] an
     * unchanged copy of it stays just below, as the original.
     */
    fun toRaster(page: InkPage, layerId: String, style: LayerStyle, keepOriginal: Boolean,
                 nextId: () -> String = { java.util.UUID.randomUUID().toString() }): InkPage {
        val index = page.layers.indexOfFirst { it.id == layerId }
        require(index >= 0) { "The layer is gone" }
        val source = page.layers[index]
        val layers = page.layers.toMutableList()
        layers[index] = style.applied(source)
        if (!keepOriginal) return page.copy(layers = layers)
        val copy = source.copy(id = nextId())
        layers.add(index, copy)
        // The kept original keeps its objects too.
        val objects = page.elements.filter { it.layerId == layerId }.map { MaterialStore.withLayer(it, copy.id) }
        return page.copy(layers = layers, elements = page.elements + objects)
    }
}
