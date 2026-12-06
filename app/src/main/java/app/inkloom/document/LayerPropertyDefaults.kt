package app.inkloom.document

import kotlinx.serialization.Serializable

/**
 * CSP's Register as default in the Layer Property palette: the effect settings a layer property
 * starts with when it is switched on. Unregistered effects start with CSP's own values.
 */
@Serializable
data class LayerPropertyDefaults(
    val edgeBorder: LayerBorderEffect.Edge? = null,
    val watercolorBorder: LayerBorderEffect.Watercolor? = null,
    val tone: LayerToneEffect? = null,
    val expression: LayerExpressionColor? = null,
    val decrease: LayerExpressionColor? = null,
    val texture: LayerTextureOverlay? = null,
    /** Extract line's line settings. */
    val lines: LayerLineExtract? = null,
) {
    val edge: LayerBorderEffect.Edge get() = edgeBorder ?: LayerBorderEffect.Edge.STANDARD
    val watercolor: LayerBorderEffect.Watercolor get() = watercolorBorder ?: LayerBorderEffect.Watercolor.STANDARD
    val toneOrDefault: LayerToneEffect get() = tone ?: LayerToneEffect.STANDARD
    val textureOrDefault: LayerTextureOverlay get() = texture ?: LayerTextureOverlay()
    val linesOrDefault: LayerLineExtract get() = lines ?: LayerLineExtract()

    /** These defaults with every effect that is on in [effects] registered. */
    fun registered(effects: LayerPropertyEffects): LayerPropertyDefaults = LayerPropertyDefaults(
        edgeBorder = effects.border as? LayerBorderEffect.Edge ?: edgeBorder,
        watercolorBorder = effects.border as? LayerBorderEffect.Watercolor ?: watercolorBorder, tone = effects.tone ?: tone, expression = effects.expression ?: expression,
        decrease = effects.decrease ?: decrease, texture = effects.texture ?: texture, lines = effects.lines ?: lines,
    )
}
