package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.PageBackground

/** One CSP layer to write; siblings run bottom to top, as in Inkloom and CSP. */
data class ClipLayerPlan(
    /** The Inkloom layer whose pixels and mask this is (the page's paper layer for a patterned paper). */
    val source: InkLayer,
    val name: String,
    val folder: Boolean,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    /** `LayerComposite`: CSP's blend mode id, 30 for pass-through folders. */
    val composite: Int = 0,
    val clipped: Boolean = false,
    val locked: Boolean = false,
    val alphaLock: Boolean = false,
    val draft: Boolean = false,
    val reference: Boolean = false,
    val collapsed: Boolean = false,
    val palette: LayerPaletteColor = LayerPaletteColor.NONE,
    val hasMask: Boolean = false,
    val maskEnabled: Boolean = true,
    /** Set for a correction layer: written as CSP's correction layer of the same kind, without pixels. */
    val adjustment: LayerAdjustment? = null,
    val children: List<ClipLayerPlan> = emptyList(),
)

/** What a page becomes in CSP: canvas, paper and the layer tree under the root folder. */
data class ClipPagePlan(
    val width: Int,
    val height: Int,
    val dpi: Float,
    val paperName: String,
    /** Opaque ARGB. */
    val paperArgb: Long,
    val paperVisible: Boolean,
    val layers: List<ClipLayerPlan>,
) {
    /** Every layer, parents after their children, in the order the writer emits them. */
    fun flatten(): List<ClipLayerPlan> {
        val out = mutableListOf<ClipLayerPlan>()
        fun walk(list: List<ClipLayerPlan>) { list.forEach { if (it.folder) walk(it.children); out += it } }
        walk(layers)
        return out
    }
}

/**
 * Maps an Inkloom page onto CSP layers (docs/clip-psd-format.md §6). Folders, names, order,
 * opacity, visibility, all blend modes, pass-through, clipping, locks, draft and reference flags,
 * colour tags, collapsed state and masks carry over as CSP structure.
 *
 * Version 1 flattens to plain raster layers everything CSP would model as its own layer kind:
 * vector strokes, text and other page objects, fill/gradient/tone generators, 3D figures, images,
 * layer colour, expression colour and border/tone property effects are rendered into the layer's
 * pixels. Frame border folders become plain folders with their frame mask (Inkloom keeps it as
 * the folder's mask) and their line layer, with the "outside frame" layers placed just above
 * them, as Inkloom composites them. Animation
 * folders become plain folders. Adjustment layers become CSP correction layers of the same kind
 * with their values ([ClipCorrection]).
 */
object ClipExportPlanner {
    /** Inkloom blend modes to CSP's `LayerComposite` ids. */
    val COMPOSITE: Map<LayerBlendMode, Int> = ClipImporter.BLEND_MODES.entries.associate { (id, mode) -> mode to id }
    const val COMPOSITE_PASS_THROUGH = 30

    fun plan(page: InkPage, width: Int, height: Int, dpi: Float, includeBackground: Boolean): ClipPagePlan {
        require(width in 1..ClipProject.MAX_CANVAS_SIDE && height in 1..ClipProject.MAX_CANVAS_SIDE &&
            width.toLong() * height <= ClipProject.MAX_CANVAS_PIXELS) { "Clip Studio export supports up to 8192 px a side and 64 megapixels" }
        val background = page.layers.firstOrNull { it.role == LayerRole.BACKGROUND }
        val paper = page.background as? PageBackground.Paper
        val plainPaper = paper != null && paper.pattern == app.inkloom.document.PaperPattern.PLAIN
        val paperVisible = includeBackground && background?.visible != false
        val children = page.layers.groupBy { it.parentId }
        fun nodes(parent: String?): List<ClipLayerPlan> = children[parent].orEmpty()
            .filter { it.role != LayerRole.BACKGROUND }
            .flatMap { node(it, ::nodes) }
        val tree = nodes(null)
        // Patterns, PDF pages and images under the page are drawn into a raster layer above the paper.
        val backdrop = if (plainPaper || background == null) emptyList() else listOf(ClipLayerPlan(
            source = background, name = background.name.ifBlank { "Paper" }, folder = false, visible = paperVisible, locked = true))
        return ClipPagePlan(width, height, dpi,
            paperName = background?.name?.ifBlank { null } ?: "Paper",
            paperArgb = ((paper?.colorArgb ?: 0xFFFFFFFFL) or 0xFF000000L) and 0xFFFFFFFFL,
            paperVisible = paperVisible,
            layers = backdrop + tree)
    }

    private fun node(layer: InkLayer, nodes: (String?) -> List<ClipLayerPlan>): List<ClipLayerPlan> {
        val folder = layer.role == LayerRole.FOLDER
        val passThrough = folder && layer.passThrough
        var inside = if (folder) nodes(layer.id) else emptyList()
        var outside = emptyList<ClipLayerPlan>()
        if (folder && layer.frame != null) {
            val split = inside.partition { it.source.outsideFrame && it.source.frameBorderOf == null }
            outside = split.first.map { if (layer.visible) it else it.copy(visible = false) }
            inside = split.second
        }
        val plan = ClipLayerPlan(
            source = layer,
            name = layer.name.ifBlank { if (folder) "Folder" else "Layer" },
            folder = folder,
            visible = layer.visible,
            opacity = layer.opacity.coerceIn(0f, 1f),
            composite = if (passThrough) COMPOSITE_PASS_THROUGH else COMPOSITE[layer.blendMode] ?: 0,
            clipped = layer.clippedToBelow,
            locked = layer.locked,
            alphaLock = layer.alphaLock && !folder,
            draft = layer.draft,
            reference = layer.reference,
            collapsed = folder && layer.collapsed,
            palette = layer.paletteColor,
            hasMask = layer.mask?.surface != null,
            maskEnabled = layer.mask?.enabled != false,
            adjustment = if (layer.role == LayerRole.ADJUSTMENT) layer.adjustment ?: LayerAdjustment() else null,
            children = inside,
        )
        return listOf(plan) + outside
    }
}
