package app.inkloom.document

/** Where a layer's palette colour shows besides its own row: its parent folders and the canvas (CSP's Layer settings). */
object LayerPaletteDisplay {
    /** Opacity of the canvas overlay. */
    const val CANVAS_OVERLAY_ALPHA = .25f

    /**
     * The colour [layer]'s row shows: its own, or for a folder without one, the topmost child (at any
     * depth) set to show its colour in the parent folder. A folder with its own colour keeps it.
     */
    fun rowColor(layers: List<InkLayer>, layer: InkLayer): LayerPaletteColor {
        if (layer.paletteColor != LayerPaletteColor.NONE || layer.role != LayerRole.FOLDER) return layer.paletteColor
        val children = layers.filter { it.parentId == layer.id }.asReversed()
        for (child in children) {
            if (child.paletteColorOnFolder && child.paletteColor != LayerPaletteColor.NONE) return child.paletteColor
            if (child.role == LayerRole.FOLDER && child.paletteColor == LayerPaletteColor.NONE) {
                val inner = rowColor(layers, child)
                if (inner != LayerPaletteColor.NONE && showsOnParent(layers, child)) return inner
            }
        }
        return LayerPaletteColor.NONE
    }

    /** The colour laid over the canvas: the uppermost shown layer set to show its colour on the canvas, or null. */
    fun canvasColor(layers: List<InkLayer>): LayerPaletteColor? = layers.asReversed().firstOrNull {
        it.paletteColorOnCanvas && it.paletteColor != LayerPaletteColor.NONE && LayerHierarchy.effectiveVisible(layers, it)
    }?.paletteColor

    /** A colourless folder passes a child's colour further up only when some child chain carries the setting. */
    private fun showsOnParent(layers: List<InkLayer>, folder: InkLayer): Boolean =
        layers.any { it.parentId == folder.id && (it.paletteColorOnFolder || (it.role == LayerRole.FOLDER && showsOnParent(layers, it))) }
}

/** Turns the two palette colour display settings of one layer on or off. */
data class LayerPaletteDisplayEdit(
    override val layerId: String,
    val beforeFolder: Boolean, val beforeCanvas: Boolean,
    val afterFolder: Boolean, val afterCanvas: Boolean,
) : LayerAppearanceEdit {
    override val isNoOp: Boolean get() = beforeFolder == afterFolder && beforeCanvas == afterCanvas

    override fun apply(page: InkPage, undo: Boolean): InkPage? {
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return null
        val (folder, canvas) = if (undo) afterFolder to afterCanvas else beforeFolder to beforeCanvas
        if (layer.paletteColorOnFolder != folder || layer.paletteColorOnCanvas != canvas) return null
        val (toFolder, toCanvas) = if (undo) beforeFolder to beforeCanvas else afterFolder to afterCanvas
        return page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(paletteColorOnFolder = toFolder, paletteColorOnCanvas = toCanvas) else it })
    }
}
