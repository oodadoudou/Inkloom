package app.inkloom.document

/**
 * One property set on every selected layer at once, as one undo step: CSP applies opacity, blending
 * mode and layer colour to all selected layers. [layerId] is the active layer; [edits] run in order.
 */
data class LayerSelectionEdit(override val layerId: String, val edits: List<LayerAppearanceEdit>) : LayerAppearanceEdit {
    override val isNoOp: Boolean get() = edits.all { it.isNoOp }

    override fun apply(page: InkPage, undo: Boolean): InkPage? =
        (if (undo) edits.asReversed() else edits).fold(page as InkPage?) { current, edit -> current?.let { edit.apply(it, undo) } }

    companion object {
        /** The active layer and the other selected ones, in page order: never the paper, never a locked layer. */
        fun targets(page: InkPage, activeId: String, selected: Set<String>): List<InkLayer> {
            val ids = selected + activeId
            return page.layers.filter { it.id in ids && it.role != LayerRole.BACKGROUND && !LayerHierarchy.effectiveLocked(page.layers, it) }
        }
    }
}
