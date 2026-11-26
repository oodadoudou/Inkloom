package app.inkloom.document

/** CSP's Layer search types. */
enum class LayerSearchKind { RASTER, VECTOR, FOLDER, ADJUSTMENT, GENERATED, FIGURE }

/** CSP's Layer search statuses. */
enum class LayerSearchStatus { VISIBLE, HIDDEN, LOCKED, CLIPPED, DRAFT, REFERENCE, MASK }

/**
 * A layer search: a name fragment plus types, statuses and palette colours. Types match any of
 * those chosen, as do colours; statuses must all hold, except that visible and hidden together
 * match either.
 */
data class LayerSearch(
    val query: String = "",
    val kinds: Set<LayerSearchKind> = emptySet(),
    val statuses: Set<LayerSearchStatus> = emptySet(),
    val colors: Set<LayerPaletteColor> = emptySet(),
) {
    val isActive: Boolean get() = query.isNotBlank() || kinds.isNotEmpty() || statuses.isNotEmpty() || colors.isNotEmpty()
    val hasFilters: Boolean get() = kinds.isNotEmpty() || statuses.isNotEmpty() || colors.isNotEmpty()

    fun toggled(kind: LayerSearchKind) = copy(kinds = kinds.toggle(kind))
    fun toggled(status: LayerSearchStatus) = copy(statuses = statuses.toggle(status))
    fun toggled(color: LayerPaletteColor) = copy(colors = colors.toggle(color))
    fun cleared() = LayerSearch(query = query)

    fun matches(layers: List<InkLayer>, layer: InkLayer): Boolean {
        val text = query.trim()
        if (text.isNotEmpty() && !layer.name.contains(text, ignoreCase = true)) return false
        if (kinds.isNotEmpty() && kindOf(layer) !in kinds) return false
        if (colors.isNotEmpty() && layer.paletteColor !in colors) return false
        val visibility = statuses.filter { it == LayerSearchStatus.VISIBLE || it == LayerSearchStatus.HIDDEN }
        if (visibility.isNotEmpty() && visibility.none { has(layers, layer, it) }) return false
        return (statuses - visibility.toSet()).all { has(layers, layer, it) }
    }

    /**
     * The panel rows to show from [ordered]: every match, with the folders holding a match kept
     * for context, in the original order.
     */
    fun rows(layers: List<InkLayer>, ordered: List<InkLayer>): List<InkLayer> {
        if (!isActive) return ordered
        val matched = layers.filter { matches(layers, it) }
        val keep = matched.flatMapTo(hashSetOf()) { match -> LayerHierarchy.ancestors(layers, match).map(InkLayer::id) + match.id }
        return ordered.filter { it.id in keep }
    }

    companion object {
        fun kindOf(layer: InkLayer): LayerSearchKind = when {
            layer.role == LayerRole.FOLDER -> LayerSearchKind.FOLDER
            layer.role == LayerRole.ADJUSTMENT || layer.adjustment != null -> LayerSearchKind.ADJUSTMENT
            layer.generator != null -> LayerSearchKind.GENERATED
            layer.figure != null -> LayerSearchKind.FIGURE
            layer.vector != null -> LayerSearchKind.VECTOR
            else -> LayerSearchKind.RASTER
        }

        fun has(layers: List<InkLayer>, layer: InkLayer, status: LayerSearchStatus): Boolean = when (status) {
            LayerSearchStatus.VISIBLE -> layer.visible
            LayerSearchStatus.HIDDEN -> !layer.visible
            LayerSearchStatus.LOCKED -> LayerHierarchy.effectiveLocked(layers, layer)
            LayerSearchStatus.CLIPPED -> layer.clippedToBelow
            LayerSearchStatus.DRAFT -> layer.draft
            LayerSearchStatus.REFERENCE -> layer.reference
            LayerSearchStatus.MASK -> layer.mask != null
        }

        private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value
    }
}
