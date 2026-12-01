package app.inkloom.brushpresetv5

import app.inkloom.document.ProcreateBrushBlend
import app.inkloom.document.WaterEdge
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/** Carries a CSP or Procreate brush's blending mode and watercolor edge into a V5 preset. */
internal object ImportedInkComposite {
    private const val REFERENCE_PAGE_WIDTH = 1600f

    fun blendMode(source: ImportedBrush): BrushBlendMode = when (source.format) {
        BrushFormat.PROCREATE -> procreate(source.procreateBrushBlendMode)
        BrushFormat.SUT -> csp(source.procreateBrushBlendMode)
        else -> BrushBlendMode.NORMAL
    }

    /** Procreate Rendering > Blend mode, stored as a CoreGraphics `CGBlendMode`. */
    fun procreate(raw: Int): BrushBlendMode = when (ProcreateBrushBlend.normalize(raw)) {
        ProcreateBrushBlend.MULTIPLY -> BrushBlendMode.MULTIPLY
        ProcreateBrushBlend.SCREEN -> BrushBlendMode.SCREEN
        ProcreateBrushBlend.OVERLAY -> BrushBlendMode.OVERLAY
        ProcreateBrushBlend.DARKEN -> BrushBlendMode.DARKEN
        ProcreateBrushBlend.LIGHTEN -> BrushBlendMode.LIGHTEN
        ProcreateBrushBlend.COLOR_DODGE -> BrushBlendMode.COLOR_DODGE
        ProcreateBrushBlend.COLOR_BURN -> BrushBlendMode.COLOR_BURN
        ProcreateBrushBlend.SOFT_LIGHT -> BrushBlendMode.SOFT_LIGHT
        ProcreateBrushBlend.HARD_LIGHT -> BrushBlendMode.HARD_LIGHT
        ProcreateBrushBlend.DIFFERENCE, ProcreateBrushBlend.EXCLUSION -> BrushBlendMode.DIFFERENCE
        ProcreateBrushBlend.HUE -> BrushBlendMode.HUE
        ProcreateBrushBlend.SATURATION -> BrushBlendMode.SATURATION
        ProcreateBrushBlend.COLOR -> BrushBlendMode.COLOR
        ProcreateBrushBlend.LUMINOSITY -> BrushBlendMode.BRIGHTNESS
        else -> BrushBlendMode.NORMAL
    }

    /**
     * CSP Variant.CompositeMode, numbered like CSP's layer blending modes. Codes for modes the
     * sub tool menu does not offer, and unknown codes, fall back to Normal.
     */
    fun csp(code: Int): BrushBlendMode = when (code) {
        1 -> BrushBlendMode.DARKEN
        2 -> BrushBlendMode.MULTIPLY
        3 -> BrushBlendMode.COLOR_BURN
        4 -> BrushBlendMode.LINEAR_BURN
        5 -> BrushBlendMode.SUBTRACT
        7 -> BrushBlendMode.LIGHTEN
        8 -> BrushBlendMode.SCREEN
        9 -> BrushBlendMode.COLOR_DODGE
        10 -> BrushBlendMode.GLOW_DODGE
        11 -> BrushBlendMode.ADD
        12 -> BrushBlendMode.ADD_GLOW
        14 -> BrushBlendMode.OVERLAY
        15 -> BrushBlendMode.SOFT_LIGHT
        16 -> BrushBlendMode.HARD_LIGHT
        21 -> BrushBlendMode.DIFFERENCE
        23 -> BrushBlendMode.HUE
        24 -> BrushBlendMode.SATURATION
        25 -> BrushBlendMode.COLOR
        26 -> BrushBlendMode.BRIGHTNESS
        else -> BrushBlendMode.NORMAL
    }

    fun watercolorEdge(source: ImportedBrush): WatercolorEdgeSettings? {
        if (!source.waterEdgeEnabled) return null
        fun distance(value: Float, unit: Int) = WaterEdge.distancePixels(value, unit, REFERENCE_PAGE_WIDTH)
            .coerceIn(0f, WatercolorEdgeSettings.MAX_DISTANCE)
        return WatercolorEdgeSettings(
            range = distance(source.waterEdgeRadius, source.waterEdgeRadiusUnit),
            opacity = source.waterEdgeOpacity.coerceIn(0f, 1f),
            darkness = source.waterEdgeDarkness.coerceIn(0f, 1f),
            blur = distance(source.waterEdgeBlur, source.waterEdgeBlurUnit),
            // Blurring width exists only with Process after brush stroke.
            afterStroke = source.waterEdgeBlur > 0f,
        )
    }

    fun apply(source: ImportedBrush, preset: BrushPresetV5): BrushPresetV5 =
        if (preset.output == BrushOutput.ERASE || (source.format != BrushFormat.SUT && source.format != BrushFormat.PROCREATE)) preset
        else preset.copy(
            deposition = preset.deposition.copy(blendMode = blendMode(source)),
            watercolorEdge = watercolorEdge(source),
        )

    /** Brushes imported before blending modes and watercolor edges executed get them once, on load. */
    fun repair(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT && source.format != BrushFormat.PROCREATE) return source
        val encoded = source.v5PresetJson ?: return source
        if (blendMode(source) == BrushBlendMode.NORMAL && !source.waterEdgeEnabled) return source
        if (encoded.contains("\"blendMode\"") || encoded.contains("\"watercolorEdge\"")) return source
        val preset = BrushPresetV5Codec.decodeOrNull(encoded) ?: return source
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(apply(source, preset)))
    }
}
