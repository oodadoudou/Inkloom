package app.inkloom.brushpresetv5

/** Tip and grain picks that need no image work: generated tips and the order of a tip sequence. */
object BrushSourceEdits {
    /** The generated tips offered beside the image tips; decoration ribbons need their own stroke settings. */
    val generatedTips: List<ProceduralTipKind> = listOf(
        ProceduralTipKind.ROUND, ProceduralTipKind.GRAPHITE, ProceduralTipKind.BRISTLE, ProceduralTipKind.CHALK,
        ProceduralTipKind.WATERCOLOR_RING, ProceduralTipKind.TRIANGLE, ProceduralTipKind.SQUARE,
    )

    /** The primary tip's images in order; empty for a generated tip. */
    fun tipPaths(preset: BrushPresetV5): List<String> =
        preset.tipTexture?.let { tip -> tip.assetPaths.ifEmpty { listOfNotNull(tip.assetPath) } }.orEmpty()

    /** The generated tip a preset draws with, or null when it stamps images. */
    fun generatedTip(preset: BrushPresetV5): ProceduralTipKind? = when {
        tipPaths(preset).isNotEmpty() -> null
        else -> preset.tipTexture?.proceduralKind ?: ProceduralTipKind.ROUND
    }

    /** Replaces the whole tip sequence with a generated tip, keeping its other tip settings. */
    fun withGeneratedTip(preset: BrushPresetV5, kind: ProceduralTipKind): BrushPresetV5 {
        val tip = preset.tipTexture ?: TipTextureSettings()
        return preset.copy(tipTexture = tip.copy(procedural = true, proceduralKind = kind, assetPath = null, assetPaths = emptyList()))
    }

    /** Moves one image of a tip sequence; [secondary] picks the dual brush's tips. Out-of-range moves change nothing. */
    fun moveTip(preset: BrushPresetV5, secondary: Boolean, from: Int, to: Int): BrushPresetV5 {
        val paths = if (secondary) preset.dual?.tipAssetPaths.orEmpty() else tipPaths(preset)
        if (from !in paths.indices || to !in paths.indices || from == to) return preset
        val moved = paths.toMutableList().apply { add(to, removeAt(from)) }.toList()
        return if (secondary) preset.copy(dual = requireNotNull(preset.dual).copy(tipAssetPaths = moved))
        else preset.copy(tipTexture = requireNotNull(preset.tipTexture).copy(assetPath = moved.first(), assetPaths = moved))
    }

    /** Where a tile dragged by [offset] pixels lands, for tiles [step] pixels apart. */
    fun dropIndex(from: Int, offset: Float, step: Float, count: Int): Int {
        if (count <= 0 || step <= 0f || !offset.isFinite()) return from
        return (from + Math.round(offset / step)).coerceIn(0, count - 1)
    }
}
