package app.inkloom.document

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** CSP layer property "Border effect": a live outline or watercolour rim around drawn pixels. */
@Serializable
sealed interface LayerBorderEffect {
    /** An outline [widthPx] page pixels wide outside the layer's opaque pixels. */
    @Serializable @SerialName("edge")
    data class Edge(val widthPx: Float = 4f, val colorArgb: Long = 0xFFFFFFFF) : LayerBorderEffect

    /** The inner rim, [rangePx] wide, is darkened by [darkness]; the inside keeps [opacity]. */
    @Serializable @SerialName("watercolor")
    data class Watercolor(val rangePx: Float = 6f, val opacity: Float = .8f, val darkness: Float = .5f) : LayerBorderEffect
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
)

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
)

/** CSP layer property "Texture overlay": the layer's brightness modulates the layers below by [strength]. */
@Serializable
data class LayerTextureOverlay(val strength: Float = 1f)

/** The layer properties together, as one undoable value. */
data class LayerPropertyEffects(
    val border: LayerBorderEffect? = null,
    val tone: LayerToneEffect? = null,
    val expression: LayerExpressionColor? = null,
    val texture: LayerTextureOverlay? = null,
) {
    val isEmpty: Boolean get() = border == null && tone == null && expression == null && texture == null
    /** Border, tone and expression colour change the layer's own pixels; texture overlay works on the layers below. */
    val hasPixelEffects: Boolean get() = border != null || tone != null || expression != null

    companion object {
        const val MAX_BORDER_PX = 64f
        const val MIN_LPI = 5f
        const val MAX_LPI = 150f
    }
}

val InkLayer.propertyEffects: LayerPropertyEffects
    get() = LayerPropertyEffects(borderEffect, toneEffect, expressionColor, textureOverlay)

fun InkLayer.withPropertyEffects(effects: LayerPropertyEffects): InkLayer =
    copy(borderEffect = effects.border, toneEffect = effects.tone, expressionColor = effects.expression,
        textureOverlay = effects.texture?.takeIf { isPaintSurfaceLayer() })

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
