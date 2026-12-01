package app.inkloom.brushpresetv5

/**
 * CSP's brush shape presets: a sub tool's tip, tip images, gap, spray and stamp, paper texture and
 * 2-brush saved under a name (Add to presets) and put on another sub tool (Apply brush shape),
 * which keeps its own size, colour behaviour and everything else.
 */
data class BrushShapePreset(val name: String, val encoded: String)

object BrushShapes {
    const val MAX_PRESETS = 100
    const val MAX_NAME = 60

    fun capture(name: String, preset: BrushPresetV5): BrushShapePreset =
        BrushShapePreset(clean(name), BrushPresetV5Codec.encode(preset))

    /** [target] with [shape]'s brush shape; null when the shape cannot be read. */
    fun apply(shape: BrushShapePreset, target: BrushPresetV5): BrushPresetV5? {
        val source = BrushPresetV5Codec.decodeOrNull(shape.encoded) ?: return null
        return target.copy(tip = source.tip.copy(size = target.tip.size), tipTexture = source.tipTexture, spacing = source.spacing,
            stamp = source.stamp, paperGrain = source.paperGrain, textureGrain = source.textureGrain, dual = source.dual)
    }

    /** One preset per line: the name, a tab, the encoded preset. */
    fun encode(presets: List<BrushShapePreset>): String = presets.take(MAX_PRESETS).joinToString("\n") { "${clean(it.name)}\t${it.encoded.replace('\n', ' ')}" }

    fun decode(text: String?): List<BrushShapePreset> = text.orEmpty().lineSequence().mapNotNull { line ->
        val name = line.substringBefore('\t', "").takeIf { it.isNotBlank() } ?: return@mapNotNull null
        BrushShapePreset(name, line.substringAfter('\t'))
    }.take(MAX_PRESETS).toList()

    /** [presets] with [preset] added, replacing one of the same name. */
    fun added(presets: List<BrushShapePreset>, preset: BrushShapePreset): List<BrushShapePreset> =
        (presets.filter { it.name != preset.name } + preset).takeLast(MAX_PRESETS)

    private fun clean(name: String) = name.replace('\t', ' ').replace('\n', ' ').trim().take(MAX_NAME)
}
