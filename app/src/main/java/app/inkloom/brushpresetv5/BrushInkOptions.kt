package app.inkloom.brushpresetv5

/** Editor options for the brush blending mode and the watercolor edge. */
internal object BrushInkOptions {
    val chinese = mutableMapOf<String, String>()
    private val DISTANCE = 0f..100f

    private fun option(
        id: String, en: String, zh: String, group: BrushOptionGroup, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (BrushPresetV5) -> Float, set: (BrushPresetV5, Float) -> BrushPresetV5,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, group, range, default, null, get, set)
    }

    private fun edge(
        id: String, en: String, zh: String, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (WatercolorEdgeSettings) -> Float, set: (WatercolorEdgeSettings, Float) -> WatercolorEdgeSettings,
    ) = option(id, en, zh, BrushOptionGroup.WATER_EDGE, range, default,
        { get(it.watercolorEdge ?: WatercolorEdgeSettings()) },
        { p, v -> p.copy(watercolorEdge = set(p.watercolorEdge ?: WatercolorEdgeSettings(), v.coerceIn(range.start, range.endInclusive))) })

    val blendMode = option("blendMode", "Blending mode", "合成模式", BrushOptionGroup.BASIC,
        0f..BrushBlendMode.entries.lastIndex.toFloat(), 0f,
        { it.deposition.blendMode.ordinal.toFloat() },
        { p, v -> p.copy(deposition = p.deposition.copy(blendMode = BrushBlendMode.entries[v.toInt().coerceIn(BrushBlendMode.entries.indices)])) })

    val edgeEnabled = option("waterEdgeEnabled", "Watercolor edge", "水彩边界", BrushOptionGroup.WATER_EDGE, 0f..1f, 0f,
        { if (it.watercolorEdge != null) 1f else 0f },
        { p, v -> p.copy(watercolorEdge = if (v >= .5f) p.watercolorEdge ?: WatercolorEdgeSettings() else null) })

    private val edgeValues = listOf(
        edge("waterEdgeRange", "Range", "范围", DISTANCE, 3f, { it.range }, { s, v -> s.copy(range = v) }),
        edge("waterEdgeOpacity", "Opacity", "透明度影响", 0f..1f, .2f, { it.opacity }, { s, v -> s.copy(opacity = v) }),
        edge("waterEdgeDarkness", "Darkness", "明度影响", 0f..1f, 0f, { it.darkness }, { s, v -> s.copy(darkness = v) }),
        edge("waterEdgeAfterStrokeEnabled", "Process after brush stroke", "笔画后处理", 0f..1f, 0f,
            { if (it.afterStroke || it.blur > 0f) 1f else 0f }, { s, v -> if (v >= .5f) s.copy(afterStroke = true) else s.copy(afterStroke = false, blur = 0f) }),
        edge("waterEdgeBlur", "Blurring width", "模糊宽度", DISTANCE, 0f, { it.blur }, { s, v -> s.copy(blur = v) }),
        edge("waterEdgeVividEnabled", "Vivid", "鲜艳", 0f..1f, 0f, { if (it.vivid) 1f else 0f }, { s, v -> s.copy(vivid = v >= .5f) }),
    )

    val all = listOf(blendMode, edgeEnabled) + edgeValues

    /** Erasers have neither; edge values appear once the edge is on. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val edge = preset.watercolorEdge
        return when {
        preset.output == BrushOutput.ERASE -> emptyList()
        edge == null -> listOf(blendMode, edgeEnabled)
        // CSP: Blurring width is there only with Process after brush stroke.
        edge.afterStroke || edge.blur > 0f -> all
        else -> all.filterNot { it.id == "waterEdgeBlur" }
        }
    }
}
