package app.inkloom.document.clip

import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.LayerAdjustment
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerColorReplacement
import app.inkloom.document.LayerPaletteColor
import app.inkloom.document.LayerRole
import app.inkloom.document.PageBackground
import app.inkloom.document.PageCropTransform
import app.inkloom.document.PageElement
import app.inkloom.document.canHavePropertyEffects

/** One .clip layer to write; siblings run bottom to top, as in Inkloom and .clip. */
data class ClipLayerPlan(
    /** The Inkloom layer whose pixels and mask this is (the page's paper layer for a patterned paper). */
    val source: InkLayer,
    val name: String,
    val folder: Boolean,
    val visible: Boolean = true,
    val opacity: Float = 1f,
    /** `LayerComposite`: the .clip blend mode id, 30 for pass-through folders. */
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
    /** Set for a correction layer: written as a .clip correction layer of the same kind, without pixels. */
    val adjustment: LayerAdjustment? = null,
    /** Set for a layer holding one text .clip can model: written as a .clip text layer, laid out on open. */
    val text: ClipTextPlan? = null,
    /** `LayerEffectInfo` ([ClipLayerEffects]): the border, and the tone when [effectTone], are .clip effects, not pixels. */
    val effects: ByteArray? = null,
    val effectTone: Boolean = false,
    /** The .clip layer colour (`DrawColor*`), not drawn into the pixels. */
    val layerColor: LayerColorReplacement? = null,
    /** Set for a paper layer (New layer > Paper): written as a .clip paper layer of this opaque colour, without pixels. */
    val paperArgb: Long? = null,
    val children: List<ClipLayerPlan> = emptyList(),
)

/** A .clip text layer's `TextLayerString` and `TextLayerAttributes` ([ClipText]). */
class ClipTextPlan(val string: ByteArray, val attributes: ByteArray)

/** What a page becomes in .clip: canvas, paper and the layer tree under the root folder. */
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
 * Maps an Inkloom page onto .clip layers (docs/clip-psd-format.md §6). Folders, names, order,
 * opacity, visibility, all blend modes, pass-through, clipping, locks, draft and reference flags,
 * colour tags, collapsed state and masks carry over as .clip structure.
 *
 * A layer holding nothing but one text .clip can model becomes a .clip text layer ([ClipText]).
 * Everything else .clip would model as its own layer kind is flattened to plain raster layers:
 * vector strokes, other text and page objects, fill/gradient/tone generators, 3D figures, images
 * and expression colour are rendered into the layer's pixels. Layer colour, Edge, Watercolor edge
 * and Tone stay .clip layer properties ([ClipLayerEffects]); a tone .clip cannot model stays in the pixels. Frame border folders become plain folders with their frame mask (Inkloom keeps it as
 * the folder's mask) and their line layer, with the "outside frame" layers placed just above
 * them, as Inkloom composites them. Animation
 * folders become plain folders. Adjustment layers become .clip correction layers of the same kind
 * with their values ([ClipCorrection]).
 */
object ClipExportPlanner {
    /** Inkloom blend modes to .clip `LayerComposite` ids. */
    val COMPOSITE: Map<LayerBlendMode, Int> = ClipImporter.BLEND_MODES.entries.associate { (id, mode) -> mode to id }
    const val COMPOSITE_PASS_THROUGH = 30

    fun plan(page: InkPage, width: Int, height: Int, dpi: Float, includeBackground: Boolean): ClipPagePlan {
        require(width in 1..ClipProject.MAX_CANVAS_SIDE && height in 1..ClipProject.MAX_CANVAS_SIDE &&
            width.toLong() * height <= ClipProject.MAX_CANVAS_PIXELS) { ".clip export supports up to 8192 px a side and 64 megapixels" }
        val background = page.layers.firstOrNull { it.role == LayerRole.BACKGROUND }
        val paper = page.background as? PageBackground.Paper
        val plainPaper = paper != null && paper.pattern == app.inkloom.document.PaperPattern.PLAIN
        val paperVisible = includeBackground && background?.visible != false
        val children = page.layers.groupBy { it.parentId }
        val texts = texts(page, width, height, dpi)
        val canvasPerPage = width / PageCropTransform.visibleWidth(page).coerceAtLeast(1f)
        fun nodes(parent: String?): List<ClipLayerPlan> = children[parent].orEmpty()
            .filter { it.role != LayerRole.BACKGROUND }
            .flatMap { node(it, ::nodes) }
            .map { plan -> properties(plan, dpi, canvasPerPage) }
            .map { plan -> texts[plan.source.id]?.let { plan.copy(text = it) } ?: plan }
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

    /**
     * Layers that hold nothing but one text .clip can model ([ClipText.writable]), with that text
     * placed on the [width] × [height] export canvas at [dpi]. Other text stays in the pixels.
     */
    private fun texts(page: InkPage, width: Int, height: Int, dpi: Float): Map<String, ClipTextPlan> {
        val projected = PageCropTransform.project(page)
        val sx = width / projected.width.coerceAtLeast(1f); val sy = height / projected.height.coerceAtLeast(1f)
        val byLayer = projected.elements.groupBy { it.layerId }
        return page.layers.filter(::onlyElements).mapNotNull { layer ->
            val text = byLayer[layer.id]?.singleOrNull() as? PageElement.Text ?: return@mapNotNull null
            if (!ClipText.writable(text)) return@mapNotNull null
            val left = Math.round(text.x * projected.width * sx); val top = Math.round(text.y * projected.height * sy)
            val w = Math.round(text.width * sx).coerceAtLeast(1); val h = Math.round(text.height * sy).coerceAtLeast(1)
            val points = text.textSize * sx * 72f / dpi.coerceAtLeast(1f)
            layer.id to ClipTextPlan(ClipText.string(text), ClipText.encode(text.copy(textSize = text.textSize * sx,
                styles = text.styles.map { it.copy(size = it.size?.times(sx)) }), left, top, w, h, points))
        }.toMap()
    }

    /** A plain layer whose look is its page objects alone: no pixels, lines, generators or effects. */
    private fun onlyElements(layer: InkLayer): Boolean = layer.role !in setOf(LayerRole.FOLDER, LayerRole.ADJUSTMENT, LayerRole.BACKGROUND) &&
        layer.rasterTileSurface == null && layer.vector == null && layer.generator == null && layer.figure == null &&
        layer.colorReplacement == null && layer.borderEffect == null && layer.toneEffect == null && layer.expressionColor == null && layer.decreaseColor == null &&
        layer.lineExtract == null && layer.textureOverlay == null && layer.frame == null

    /**
     * A paper layer a .clip paper layer shows the same: an opaque colour at full opacity, normal
     * blend, unclipped, outside folders, with no mask or layer property. Any other stays in the pixels.
     */
    private fun paperColor(layer: InkLayer): Long? {
        val fill = layer.generator as? app.inkloom.document.LayerGenerator.Fill ?: return null
        val plain = fill.paper && (fill.colorArgb ushr 24) == 0xFFL && layer.parentId == null && layer.mask?.surface == null &&
            layer.opacity >= 1f && layer.blendMode == LayerBlendMode.NORMAL && !layer.clippedToBelow &&
            layer.colorReplacement == null && layer.borderEffect == null && layer.toneEffect == null && layer.expressionColor == null &&
            layer.decreaseColor == null && layer.lineExtract == null && layer.textureOverlay == null
        return if (plain) fill.colorArgb and 0xFFFFFFFFL else null
    }

    /** Border, tone and layer colour as .clip layer properties where .clip can model them. */
    private fun properties(plan: ClipLayerPlan, dpi: Float, canvasPerPage: Float): ClipLayerPlan {
        val layer = plan.source
        // A flattened folder has every property in its pixels.
        if (plan.adjustment != null || !layer.canHavePropertyEffects() || (layer.role == LayerRole.FOLDER && !plan.folder)) return plan
        // The tone comes before the edge, so an edge .clip cannot place keeps the tone in the pixels with it.
        if (!ClipLayerEffects.writable(layer.borderEffect)) return plan.copy(layerColor = null)
        val tone = layer.toneEffect?.takeIf { ClipLayerEffects.writable(it) }
        val effects = if (layer.borderEffect != null || tone != null) ClipLayerEffects.encode(layer.borderEffect, tone, dpi, canvasPerPage) else null
        return plan.copy(effects = effects, effectTone = tone != null, layerColor = if (plan.folder) null else layer.colorReplacement)
    }

    /**
     * A folder whose own properties .clip has no folder property for (Extract line, an edge not outside, expression and
     * reduced colour, texture, layer colour): written as one raster layer of what it shows. Frame
     * border folders stay folders.
     */
    private fun flattened(layer: InkLayer): Boolean = layer.role == LayerRole.FOLDER && layer.frame == null &&
        (layer.lineExtract != null || layer.expressionColor != null || layer.decreaseColor != null || layer.textureOverlay != null || layer.colorReplacement != null ||
            !ClipLayerEffects.writable(layer.borderEffect))

    private fun node(layer: InkLayer, nodes: (String?) -> List<ClipLayerPlan>): List<ClipLayerPlan> {
        val folder = layer.role == LayerRole.FOLDER && !flattened(layer)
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
            paperArgb = paperColor(layer),
            children = inside,
        )
        return listOf(plan) + outside
    }
}
