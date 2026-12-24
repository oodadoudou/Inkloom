package app.inkloom.document

import app.inkloom.engine.v5.selection.SelectionStrokePlacement
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Layer property "Border effect": a live outline or watercolour rim around drawn pixels. */
@Serializable
sealed interface LayerBorderEffect {
    /**
     * An outline [widthPx] page pixels wide round the layer's pixels; [antiAlias] off gives a hard rim.
     * [placement]: outside them, over their own rim, or half to each side.
     */
    @Serializable @SerialName("edge")
    data class Edge(val widthPx: Float = 4f, val colorArgb: Long = 0xFFFFFFFF, val antiAlias: Boolean = true,
                    val placement: SelectionStrokePlacement = SelectionStrokePlacement.OUTSIDE) : LayerBorderEffect {
        companion object {
            /** Edge when first switched on: 3 px, white, anti-aliased. */
            val STANDARD = Edge(widthPx = 3f, colorArgb = 0xFFFFFFFF, antiAlias = true)
        }
    }

    /**
     * The inner rim, [rangePx] wide, is darkened by [darkness]; the inside keeps [opacity]; [blurPx] softens
     * the rim. [vivid] deepens the paint's own colour at the rim instead of mixing it with black.
     */
    @Serializable @SerialName("watercolor")
    data class Watercolor(val rangePx: Float = 6f, val opacity: Float = .8f, val darkness: Float = .5f, val blurPx: Float = 0f,
                          val vivid: Boolean = false) : LayerBorderEffect {
        companion object {
            /** Watercolor edge when first chosen: range 5, opacity 50, darkness 20, blur width 10. */
            val STANDARD = Watercolor(rangePx = 5f, opacity = .5f, darkness = .2f, blurPx = 10f)
        }
    }
}

/** Where a tone's dot size comes from: "Use color of image" or "Use brightness of image". */
@Serializable
enum class ToneDensitySource {
    /** Dots on white: the layer's own pixels become black dots and white gaps. */
    IMAGE_COLOR,
    /** Dots only: the gaps are transparent, so lower layers show between the dots. */
    IMAGE_BRIGHTNESS,
}

/** One posterization band: brightness (0–255) below [threshold] gets [densityPercent] dots. */
@Serializable
data class TonePosterizeStep(val threshold: Int, val densityPercent: Int)

/** Tone Posterization: the image's brightness falls into bands, each one dot density; above the last band, none. */
@Serializable
data class TonePosterize(val steps: List<TonePosterizeStep> = DEFAULT_STEPS) {
    /** Bands sorted by threshold, values clamped to their ranges. */
    val normalized: List<TonePosterizeStep> get() = steps
        .map { TonePosterizeStep(it.threshold.coerceIn(0, 255), it.densityPercent.coerceIn(0, 100)) }
        .sortedBy { it.threshold }.take(MAX_STEPS)

    /** The dot density (0–1) for a darkness (0 white … 1 black). */
    fun density(darkness: Float): Float {
        val brightness = ((1f - darkness.coerceIn(0f, 1f)) * 255f)
        return normalized.firstOrNull { brightness < it.threshold }?.densityPercent?.div(100f) ?: 0f
    }

    companion object {
        /** Starting bands: below 60 → 50 %, below 120 → 30 %. */
        val DEFAULT_STEPS = listOf(TonePosterizeStep(60, 50), TonePosterizeStep(120, 30))
        const val MAX_STEPS = 8
    }
}

/** Layer property "Tone": the layer's brightness shown as halftone dots. */
@Serializable
data class LayerToneEffect(
    val linesPerInch: Float = 60f,
    val angleDegrees: Float = 45f,
    val dot: ToneDotShape = ToneDotShape.CIRCLE,
    /** Dot position within the cell, in cells. */
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    /** Noise grain in page pixels. */
    val noiseSize: Float = 1f,
    val density: ToneDensitySource = ToneDensitySource.IMAGE_BRIGHTNESS,
    /** "Reflect layer opacity": alpha shrinks the dots, which stay opaque; off keeps the dot size and fades them. */
    val reflectOpacity: Boolean = false,
    /** Null: the dot size follows the brightness continuously. */
    val posterize: TonePosterize? = null,
) {
    companion object {
        /** Tone when first switched on: 60 lpi, 45°, circle, image colour, reflect layer opacity. */
        val STANDARD = LayerToneEffect(linesPerInch = 60f, angleDegrees = 45f, density = ToneDensitySource.IMAGE_COLOR, reflectOpacity = true)
    }
}

@Serializable
enum class LayerExpressionMode { GRAY, MONOCHROME }

/** Layer property "Expression color"; absent means the layer shows in colour. */
@Serializable
data class LayerExpressionColor(
    val mode: LayerExpressionMode = LayerExpressionMode.GRAY,
    /** Monochrome only: pixels darker than this brightness become black, the rest white. */
    val threshold: Float = .5f,
    /** Monochrome only: pixels less opaque than this become transparent. */
    val alphaThreshold: Float = .5f,
    /** Monochrome only: the white part is shown (white drawing colour); off leaves it transparent. */
    val showWhite: Boolean = true,
    /** Monochrome only: "Reflect layer opacity"; off splits the colours alone and keeps each pixel's opacity. */
    val reflectOpacity: Boolean = true,
)

/**
 * Layer property "Extract line" (layerpropuseline): the layer shown as the lines found in it, live,
 * with the settings of Convert to lines and tones' lines. Percentages are 0–100; [widthPx] and
 * [noisePx] are page pixels; [blackFill] fills areas darker than it solid (0 is off).
 */
@Serializable
data class LayerLineExtract(
    val edge: Float = 50f,
    val threshold: Float = 50f,
    val widthPx: Float = 1f,
    val noisePx: Int = 2,
    val blackFill: Float = 0f,
) {
    /** The engine's line settings at [scale] projection pixels per page pixel, kept in their ranges. */
    fun parameters(scale: Float = 1f): app.inkloom.engine.v5.tools.LineExtractionParameters {
        val s = if (scale.isFinite() && scale > 0f) scale else 1f
        return app.inkloom.engine.v5.tools.LineExtractionParameters(
            edge = edge.coerceIn(0f, 100f), threshold = threshold.coerceIn(0f, 100f),
            width = (widthPx * s).coerceIn(1f, app.inkloom.engine.v5.tools.RasterLineExtraction.MAX_WIDTH),
            noise = (noisePx * s).toInt().coerceIn(0, app.inkloom.engine.v5.tools.RasterLineExtraction.MAX_NOISE),
            blackFill = blackFill.coerceIn(0f, 100f))
    }

    companion object {
        fun of(p: app.inkloom.engine.v5.tools.LineExtractionParameters) = LayerLineExtract(p.edge, p.threshold, p.width, p.noise, p.blackFill)
    }
}

/** Layer property "Texture overlay": the layer's brightness modulates the layers below by [strength]. */
@Serializable
data class LayerTextureOverlay(val strength: Float = 1f)

/**
 * Layer property "Texture": paper grain laid over the layer's own pixels, which thin out in the
 * paper's pits by [strength] (0–1). [scalePercent] sizes the grain as the brushes' paper grain does.
 * [granulation] (0–1) lets pigment settle in a finer relief: deeper colour in its pits, paler on top.
 */
@Serializable
data class LayerPaperTexture(val strength: Float = .5f, val scalePercent: Float = 100f, val granulation: Float = 0f) {
    companion object {
        const val MIN_SCALE = 25f
        const val MAX_SCALE = 400f
    }
}

/** Layer colour when first switched on: #3E8CEC for black, white kept white. */
val DEFAULT_LAYER_COLOR = LayerColorReplacement(darkArgb = 0xFF3E8CEC, lightArgb = 0xFFFFFFFF)

/** The layer properties together, as one undoable value. */
data class LayerPropertyEffects(
    val border: LayerBorderEffect? = null,
    val tone: LayerToneEffect? = null,
    val expression: LayerExpressionColor? = null,
    val texture: LayerTextureOverlay? = null,
    val decrease: LayerExpressionColor? = null,
    val lines: LayerLineExtract? = null,
    val paper: LayerPaperTexture? = null,
) {
    val isEmpty: Boolean get() = border == null && tone == null && expression == null && texture == null && decrease == null && lines == null && paper == null
    /** Border, lines, tone, paper and the colour views change how the layer's own pixels show; texture overlay works on the layers below. */
    val hasPixelEffects: Boolean get() = border != null || tone != null || expression != null || decrease != null || lines != null || paper != null

    companion object {
        const val MAX_BORDER_PX = 64f
        const val MIN_LPI = 5f
        const val MAX_LPI = 150f
    }
}

val InkLayer.propertyEffects: LayerPropertyEffects
    get() = LayerPropertyEffects(borderEffect, toneEffect, expressionColor, textureOverlay, decreaseColor, lineExtract, paperTexture)

fun InkLayer.withPropertyEffects(effects: LayerPropertyEffects): InkLayer =
    copy(borderEffect = effects.border, toneEffect = effects.tone, expressionColor = effects.expression,
        textureOverlay = effects.texture?.takeIf { isPaintSurfaceLayer() }, decreaseColor = effects.decrease, lineExtract = effects.lines,
        paperTexture = effects.paper)

/** Texture overlay strength for the compositor, or null when the layer draws itself normally. */
val InkLayer.textureOverlayStrength: Float?
    get() = textureOverlay?.takeIf { isPaintSurfaceLayer() }?.strength?.takeIf(Float::isFinite)?.coerceIn(0f, 1f)

fun InkLayer.hasPropertyEffects(): Boolean = !propertyEffects.isEmpty

/** Paint layers and normal folders show layer properties; Through folders and adjustments do not. */
fun InkLayer.canHavePropertyEffects(): Boolean =
    isPaintSurfaceLayer() || (role == LayerRole.FOLDER && !passThrough)

/** A folder whose own layer properties act on what is inside it (Edge, Tone, Extract line, colours, texture). */
fun InkLayer.hasFolderProperties(): Boolean = role == LayerRole.FOLDER && (borderEffect != null || toneEffect != null ||
    expressionColor != null || decreaseColor != null || lineExtract != null || textureOverlay != null || paperTexture != null ||
    colorReplacement != null)

/** Every layer inside folder [folderId] at any depth, in [layers]' order. */
fun layersInside(layers: List<InkLayer>, folderId: String): List<InkLayer> {
    val byId = layers.associateBy { it.id }
    fun inside(layer: InkLayer): Boolean {
        var parent = layer.parentId
        val seen = HashSet<String>()
        while (parent != null && seen.add(parent)) { if (parent == folderId) return true; parent = byId[parent]?.parentId }
        return false
    }
    return layers.filter(::inside)
}

/** One undoable change of a layer's border, tone and expression colour. */
data class LayerPropertyEffectsEdit(
    override val layerId: String,
    val before: LayerPropertyEffects,
    val after: LayerPropertyEffects,
) : LayerAppearanceEdit {
    override val isNoOp: Boolean get() = before == after

    override fun apply(page: InkPage, undo: Boolean): InkPage? {
        val layer = page.layers.firstOrNull { it.id == layerId && it.canHavePropertyEffects() } ?: return null
        if (layer.propertyEffects != if (undo) after else before) return null
        val value = if (undo) before else after
        return page.copy(layers = page.layers.map { if (it.id == layerId) it.withPropertyEffects(value) else it })
    }
}
