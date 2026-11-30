package app.inkloom.brushpresetv5

/** Editor options for per-tip and per-stroke colour jitter. */
internal object BrushColorJitterOptions {
    val chinese = mutableMapOf<String, String>()
    private val HUE = 0f..180f
    private val UNIT = 0f..1f

    private fun jitter(
        id: String, en: String, zh: String, range: ClosedFloatingPointRange<Float>,
        get: (ColorJitterSettings) -> Float, set: (ColorJitterSettings, Float) -> ColorJitterSettings,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, BrushOptionGroup.COLOR_JITTER, range, 0f, null,
            { get(it.stamp?.colorJitter ?: ColorJitterSettings()) },
            { p, v ->
                val stamp = p.stamp ?: StampSettings()
                val next = set(stamp.colorJitter ?: ColorJitterSettings(), v.coerceIn(range.start, range.endInclusive))
                p.copy(stamp = stamp.copy(colorJitter = next))
            })
    }

    val enabled: BrushOptionDescriptor = run {
        chinese["colorJitterEnabled"] = "颜色抖动"
        BrushOptionDescriptor("colorJitterEnabled", "Color jitter", BrushOptionGroup.COLOR_JITTER, UNIT, 0f, null,
            { if (it.stamp?.colorJitter != null) 1f else 0f },
            { p, v ->
                val stamp = p.stamp ?: StampSettings()
                p.copy(stamp = stamp.copy(colorJitter = if (v >= .5f) stamp.colorJitter ?: ColorJitterSettings() else null))
            })
    }

    private val values = listOf(
        jitter("colorJitterHue", "Hue", "色相", HUE, { it.hueDegrees }, { s, v -> s.copy(hueDegrees = v) }),
        jitter("colorJitterSaturation", "Saturation", "饱和度", UNIT, { it.saturation }, { s, v -> s.copy(saturation = v) }),
        jitter("colorJitterValue", "Brightness", "明度", UNIT, { it.value }, { s, v -> s.copy(value = v) }),
        jitter("colorJitterSubColor", "Sub color", "副色", UNIT, { it.subColorMix }, { s, v -> s.copy(subColorMix = v) }),
        jitter("colorJitterStrokeHue", "Stroke hue", "每笔色相", HUE, { it.strokeHueDegrees }, { s, v -> s.copy(strokeHueDegrees = v) }),
        jitter("colorJitterStrokeSaturation", "Stroke saturation", "每笔饱和度", UNIT, { it.strokeSaturation }, { s, v -> s.copy(strokeSaturation = v) }),
        jitter("colorJitterStrokeValue", "Stroke brightness", "每笔明度", UNIT, { it.strokeValue }, { s, v -> s.copy(strokeValue = v) }),
        jitter("colorJitterStrokeSubColor", "Stroke sub color", "每笔副色", UNIT, { it.strokeSubColorMix }, { s, v -> s.copy(strokeSubColorMix = v) }),
        jitter("colorJitterTarget", "Change target", "变更对象", 0f..2f, { it.target.toFloat() }, { s, v -> s.copy(target = v.toInt()) }),
    )

    val all = listOf(enabled) + values

    /** Painting stamp brushes only; the amounts appear once jitter is on. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val backend = CompiledBrushProgramV5.compile(preset).backend
        if (preset.output == BrushOutput.ERASE) return emptyList()
        if (backend != RenderBackend.ASSET_STAMP && backend != RenderBackend.PROCEDURAL_STAMP) return emptyList()
        return if (preset.stamp?.colorJitter == null) listOf(enabled) else all
    }
}
