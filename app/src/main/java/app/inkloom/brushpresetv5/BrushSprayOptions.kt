package app.inkloom.brushpresetv5

/** Editor options for spray, ribbon and the tip order of stamp brushes. */
internal object BrushSprayOptions {
    val chinese = mutableMapOf<String, String>()

    private fun stampOption(
        id: String, en: String, zh: String, group: BrushOptionGroup, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (StampSettings) -> Float, set: (StampSettings, Float) -> StampSettings,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, group, range, default, null,
            { get(it.stamp ?: StampSettings()) },
            { p, v -> p.copy(stamp = set(p.stamp ?: StampSettings(), v.coerceIn(range.start, range.endInclusive))) })
    }

    private fun spray(
        id: String, en: String, zh: String, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (SpraySettings) -> Float, set: (SpraySettings, Float) -> SpraySettings,
    ) = stampOption(id, en, zh, BrushOptionGroup.SPRAY, range, default,
        { get(it.spray ?: SpraySettings()) }, { s, v -> s.copy(spray = set(s.spray ?: SpraySettings(), v)) })

    val sprayEnabled = stampOption("sprayEnabled", "Spray", "喷洒", BrushOptionGroup.SPRAY, 0f..1f, 0f,
        { if (it.spray != null) 1f else 0f }, { s, v -> s.copy(spray = if (v >= .5f) s.spray ?: SpraySettings() else null) })

    private val sprayValues = listOf(
        spray("sprayParticleSize", "Particle size", "粒子大小", 1f..400f, 100f, { it.particleSize }, { s, v -> s.copy(particleSize = v) }),
        spray("sprayDensity", "Particle density", "粒子密度", 1f..100f, 1f, { it.density }, { s, v -> s.copy(density = v) }),
        spray("sprayBias", "Spray bias", "喷洒偏差", -100f..100f, 0f, { it.bias }, { s, v -> s.copy(bias = v) }),
        spray("spraySpread", "Spread", "喷洒范围", 0f..4f, 1f, { it.spread }, { s, v -> s.copy(spread = v) }),
    )

    val ribbon = stampOption("stampRibbonEnabled", "Ribbon", "带状", BrushOptionGroup.TIP, 0f..1f, 0f,
        { if (it.ribbon) 1f else 0f }, { s, v -> s.copy(ribbon = v >= .5f) })

    val tipOrder = stampOption("tipOrder", "Tip order", "笔尖顺序", BrushOptionGroup.TIP,
        0f..TipOrder.entries.lastIndex.toFloat(), 0f,
        { it.tipOrder.ordinal.toFloat() }, { s, v -> s.copy(tipOrder = TipOrder.entries[v.toInt().coerceIn(TipOrder.entries.indices)]) })

    val all = listOf(sprayEnabled) + sprayValues + listOf(ribbon, tipOrder)

    /** Stamp brushes only; spray values once spray is on, the order once there is more than one tip. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val backend = CompiledBrushProgramV5.compile(preset).backend
        if (backend != RenderBackend.ASSET_STAMP && backend != RenderBackend.PROCEDURAL_STAMP) return emptyList()
        val tips = preset.tipTexture?.assetPaths?.size ?: 0
        return listOf(sprayEnabled) +
            (if (preset.stamp?.spray != null) sprayValues else emptyList()) +
            ribbon +
            (if (tips > 1) listOf(tipOrder) else emptyList())
    }
}
