package app.inkloom.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** CSP layer property "Border effect": a live outline or watercolour rim around drawn pixels. */
@Serializable
sealed interface LayerBorderEffect {
    /** An outline [widthPx] page pixels wide outside the layer's pixels; [antiAlias] off gives a hard rim. */
    @Serializable @SerialName("edge")
    data class Edge(val widthPx: Float = 4f, val colorArgb: Long = 0xFFFFFFFF, val antiAlias: Boolean = true) : LayerBorderEffect {
        companion object {
            /** CSP's Edge when first switched on: 3 px, white, anti-aliased. */
            val CSP = Edge(widthPx = 3f, colorArgb = 0xFFFFFFFF, antiAlias = true)
        }
    }

    /** The inner rim, [rangePx] wide, is darkened by [darkness]; the inside keeps [opacity]; [blurPx] softens the rim. */
    @Serializable @SerialName("watercolor")
    data class Watercolor(val rangePx: Float = 6f, val opacity: Float = .8f, val darkness: Float = .5f, val blurPx: Float = 0f) : LayerBorderEffect {
        companion object {
            /** CSP's Watercolor edge when first chosen: range 5, opacity 50, darkness 20, blur width 10. */
            val CSP = Watercolor(rangePx = 5f, opacity = .5f, darkness = .2f, blurPx = 10f)
        }
    }
}

/** Where a tone's dot size comes from: CSP's "Use color of image" or "Use brightness of image". */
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

/** CSP's tone Posterization: the image's brightness falls into bands, each one dot density; above the last band, none. */
@Serializable
data class TonePosterize(val steps: List<TonePosterizeStep> = CSP_STEPS) {
    /** Bands sorted by threshold, values clamped to CSP's ranges. */
    val normalized: List<TonePosterizeStep> get() = steps
        .map { TonePosterizeStep(it.threshold.coerceIn(0, 255), it.densityPercent.coerceIn(0, 100)) }
        .sortedBy { it.threshold }.take(MAX_STEPS)

    /** The dot density (0–1) for a darkness (0 white … 1 black). */
    fun density(darkness: Float): Float {
        val brightness = ((1f - darkness.coerceIn(0f, 1f)) * 255f)
        return normalized.firstOrNull { brightness < it.threshold }?.densityPercent?.div(100f) ?: 0f
    }

    companion object {
        /** CSP's starting bands: below 60 → 50 %, below 120 → 30 %. */
        val CSP_STEPS = listOf(TonePosterizeStep(60, 50), TonePosterizeStep(120, 30))
        const val MAX_STEPS = 8
    }
}

/** CSP layer property "Tone": the layer's brightness shown as halftone dots. */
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
    /** CSP's "Reflect layer opacity": alpha shrinks the dots, which stay opaque; off keeps the dot size and fades them. */
    val reflectOpacity: Boolean = false,
    /** Null: the dot size follows the brightness continuously. */
    val posterize: TonePosterize? = null,
) {
    companion object {
        /** CSP's Tone when first switched on: 60 lpi, 45°, circle, image colour, reflect layer opacity. */
        val CSP = LayerToneEffect(linesPerInch = 60f, angleDegrees = 45f, density = ToneDensitySource.IMAGE_COLOR, reflectOpacity = true)
    }
}

@Serializable
enum class LayerExpressionMode { GRAY, MONOCHROME }

/** CSP layer property "Expression color"; absent means the layer shows in colour. */
@Serializable
data class LayerExpressionColor(
    val mode: LayerExpressionMode = LayerExpressionMode.GRAY,
    /** Monochrome only: pixels darker than this brightness become black, the rest white. */
    val threshold: Float = .5f,
    /** Monochrome only: pixels less opaque than this become transparent. */
    val alphaThreshold: Float = .5f,
    /** Monochrome only: the white part is shown (CSP's white drawing colour); off leaves it transparent. */
    val showWhite: Boolean = true,
    /** Monochrome only: CSP's "Reflect layer opacity"; off splits the colours alone and keeps each pixel's opacity. */
    val reflectOpacity: Boolean = true,
)

/** CSP layer property "Texture overlay": the layer's brightness modulates the layers below by [strength]. */
@Serializable
data class LayerTextureOverlay(val strength: Float = 1f)

/** CSP's layer colour when first switched on: #3E8CEC for black, white kept white. */
val CSP_LAYER_COLOR = LayerColorReplacement(darkArgb = 0xFF3E8CEC, lightArgb = 0xFFFFFFFF)

/** The layer properties together, as one undoable value. */
data class LayerPropertyEffects(
    val border: LayerBorderEffect? = null,
    val tone: LayerToneEffect? = null,
    val expression: LayerExpressionColor? = null,
    val texture: LayerTextureOverlay? = null,
    val decrease: LayerExpressionColor? = null,
) {
    val isEmpty: Boolean get() = border == null && tone == null && expression == null && texture == null && decrease == null
    /** Border, tone and the colour views change how the layer's own pixels show; texture overlay works on the layers below. */
    val hasPixelEffects: Boolean get() = border != null || tone != null || expression != null || decrease != null

    companion object {
        const val MAX_BORDER_PX = 64f
        const val MIN_LPI = 5f
        const val MAX_LPI = 150f
    }
}

val InkLayer.propertyEffects: LayerPropertyEffects
    get() = LayerPropertyEffects(borderEffect, toneEffect, expressionColor, textureOverlay, decreaseColor)

fun InkLayer.withPropertyEffects(effects: LayerPropertyEffects): InkLayer =
    copy(borderEffect = effects.border, toneEffect = effects.tone, expressionColor = effects.expression,
        textureOverlay = effects.texture?.takeIf { isPaintSurfaceLayer() }, decreaseColor = effects.decrease)

/** Texture overlay strength for the compositor, or null when the layer draws itself normally. */
val InkLayer.textureOverlayStrength: Float?
    get() = textureOverlay?.takeIf { isPaintSurfaceLayer() }?.strength?.takeIf(Float::isFinite)?.coerceIn(0f, 1f)

fun InkLayer.hasPropertyEffects(): Boolean = !propertyEffects.isEmpty

/** Paint layers and normal folders show layer properties; Through folders and adjustments do not. */
fun InkLayer.canHavePropertyEffects(): Boolean =
    isPaintSurfaceLayer() || (role == LayerRole.FOLDER && !passThrough)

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
