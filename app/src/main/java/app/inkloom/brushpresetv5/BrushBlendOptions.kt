package app.inkloom.brushpresetv5

/**
 * The settings of a brush that moves or softens paint instead of laying it down. Only what the
 * blend engine carries out is offered: size and density with their pressure, the edge, and the
 * brush's own rows.
 */
internal object BrushBlendOptions {
    private fun blend(id: String, label: String, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (BlendBrushSettings) -> Float, set: (BlendBrushSettings, Float) -> BlendBrushSettings) =
        BrushOptionDescriptor(id, label, BrushOptionGroup.WET_MIX, range, default, null,
            get = { get(it.blend ?: BlendBrushSettings()) },
            set = { preset, value -> preset.copy(blend = set(preset.blend ?: BlendBrushSettings(), value)) })

    private val coloringEnabled = blend("blendColoringEnabled", "Colouring", 0f..1f, 0f,
        { if (it.coloringEnabled) 1f else 0f }, { p, v -> p.copy(coloringEnabled = v >= .5f) })
    private val coloring = blend("blendColoring", "Colouring amount", 0f..1f, .2f, { it.coloring }, { p, v -> p.copy(coloring = v) })
    private val smudgeOnlyPressure = blend("blendSmudgeOnlyPressure", "Non-colouring pressure", 0f..1f, .9f,
        { it.smudgeOnlyPressure }, { p, v -> p.copy(smudgeOnlyPressure = v) })
    private val blurWidth = blend("blendBlurWidth", "Blur width", 0f..BlendBrushSettings.MAX_BLUR_WIDTH, BlendBrushSettings.MAX_BLUR_WIDTH,
        { it.blurWidth }, { p, v -> p.copy(blurWidth = v) })

    val all = listOf(coloringEnabled, coloring, smudgeOnlyPressure, blurWidth)

    val chinese = mapOf("blendColoringEnabled" to "着色", "blendColoring" to "着色量",
        "blendSmudgeOnlyPressure" to "非着色笔压", "blendBlurWidth" to "模糊宽度")

    /** The shared options a blend brush carries out, whatever family its tip came from. */
    val shared = setOf("size", "opacity", "hardness", "pressureSizeEnabled", "pressureSizeMinimum", "pressureSizeCurveShape",
        "pressureOpacityEnabled", "pressureOpacityMinimum", "pressureOpacityCurveShape", "motionFiltering", "motionExpression", "smoothing")

    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val settings = preset.blend ?: return emptyList()
        return when {
            settings.blurs -> listOf(blurWidth)
            settings.coloringEnabled -> listOf(coloringEnabled, coloring, smudgeOnlyPressure)
            else -> listOf(coloringEnabled)
        }
    }
}
