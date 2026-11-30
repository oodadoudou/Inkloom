package app.inkloom.brushpresetv5

/**
 * Brush Studio rows for settings the engine runs that had none: tip flips, Blend brush tips with
 * Darken, Direction of thickness, Specify by size on screen, the spray's pressure and "particle
 * size follows brush size", and the dual brush's spray.
 */
internal object BrushTipRows {
    val chinese = mutableMapOf<String, String>()

    private fun row(id: String, en: String, zh: String, group: BrushOptionGroup, range: ClosedFloatingPointRange<Float>,
                    get: (BrushPresetV5) -> Float, set: (BrushPresetV5, Float) -> BrushPresetV5): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, group, range, range.start, null, get,
            { p, v -> set(p, v.coerceIn(range.start, range.endInclusive)) })
    }

    private fun flag(on: Boolean) = if (on) 1f else 0f
    private fun on(value: Float) = value >= .5f
    private fun BrushPresetV5.tipTexture(change: (TipTextureSettings) -> TipTextureSettings) =
        copy(tipTexture = change(tipTexture ?: TipTextureSettings()))
    private fun BrushPresetV5.spray(change: (SpraySettings) -> SpraySettings) =
        copy(stamp = (stamp ?: StampSettings()).let { it.copy(spray = change(it.spray ?: SpraySettings())) })
    private fun BrushPresetV5.dualSpray(change: (SpraySettings?) -> SpraySettings?) =
        copy(dual = requireNotNull(dual).let { it.copy(spray = change(it.spray)) })

    /** CSP's flip choices in its order: Off, Flip, Random, Flip on reversed strokes. */
    val FLIPS = listOf(TipFlip.OFF, TipFlip.ON, TipFlip.RANDOM, TipFlip.REVERSED)

    val tip = listOf(
        row("tipFlipHorizontal", "Flip horizontal", "水平翻转", BrushOptionGroup.TIP, 0f..3f,
            { FLIPS.indexOf(it.tipTexture?.flipHorizontal ?: TipFlip.OFF).toFloat() },
            { p, v -> p.tipTexture { it.copy(flipHorizontal = FLIPS[v.toInt()]) } }),
        row("tipFlipVertical", "Flip vertical", "垂直翻转", BrushOptionGroup.TIP, 0f..3f,
            { FLIPS.indexOf(it.tipTexture?.flipVertical ?: TipFlip.OFF).toFloat() },
            { p, v -> p.tipTexture { it.copy(flipVertical = FLIPS[v.toInt()]) } }),
        row("tipDarkenEnabled", "Blend brush tips with Darken", "以变暗混合笔尖", BrushOptionGroup.TIP, 0f..1f,
            { flag(it.tipTexture?.darken == true) }, { p, v -> p.tipTexture { it.copy(darken = on(v)) } }),
    )
    val thicknessDirection = row("thicknessDirection", "Direction of thickness", "厚度方向", BrushOptionGroup.TIP, 0f..1f,
        { flag(it.tip.thicknessVertical) }, { p, v -> p.copy(tip = p.tip.copy(thicknessVertical = on(v))) })
    val sizeOnScreen = row("sizeOnScreenEnabled", "Specify by size on screen", "按画面尺寸指定", BrushOptionGroup.BASIC, 0f..1f,
        { flag(it.tip.sizeOnScreen == true) }, { p, v -> p.copy(tip = p.tip.copy(sizeOnScreen = on(v))) })
    val spray = listOf(
        row("sprayParticleSizeTracksEnabled", "Brush size", "随笔刷大小", BrushOptionGroup.SPRAY, 0f..1f,
            { flag(it.stamp?.spray?.particleSizeTracksBrush != false) }, { p, v -> p.spray { it.copy(particleSizeTracksBrush = on(v)) } }),
        row("particleSizePressureEnabled", "Pressure → Particle size", "笔压控制粒子大小", BrushOptionGroup.SPRAY, 0f..1f,
            { flag(it.stamp?.spray?.particleSizePressureEnabled == true) }, { p, v -> p.spray { it.copy(particleSizePressureEnabled = on(v)) } }),
        row("particleSizePressureMinimum", "Particle size pressure minimum", "粒子大小笔压最小值", BrushOptionGroup.SPRAY, 0f..1f,
            { it.stamp?.spray?.particleSizePressureMinimum ?: 0f }, { p, v -> p.spray { it.copy(particleSizePressureMinimum = v) } }),
        row("particleDensityPressureEnabled", "Pressure → Particle density", "笔压控制粒子密度", BrushOptionGroup.SPRAY, 0f..1f,
            { flag(it.stamp?.spray?.densityPressureEnabled == true) }, { p, v -> p.spray { it.copy(densityPressureEnabled = on(v)) } }),
        row("particleDensityPressureMinimum", "Particle density pressure minimum", "粒子密度笔压最小值", BrushOptionGroup.SPRAY, 0f..1f,
            { it.stamp?.spray?.densityPressureMinimum ?: 0f }, { p, v -> p.spray { it.copy(densityPressureMinimum = v) } }),
    )
    val dualSprayEnabled = row("dualSprayEnabled", "Secondary spray", "第二笔刷喷洒", BrushOptionGroup.DUAL_STROKE, 0f..1f,
        { flag(it.dual?.spray != null) }, { p, v -> p.dualSpray { if (on(v)) it ?: SpraySettings() else null } })
    val dualSpray = listOf(
        row("dualSprayParticleSize", "Secondary particle size", "第二笔刷粒子大小", BrushOptionGroup.DUAL_STROKE, 1f..400f,
            { it.dual?.spray?.particleSize ?: 100f }, { p, v -> p.dualSpray { (it ?: SpraySettings()).copy(particleSize = v) } }),
        row("dualSprayDensity", "Secondary particle density", "第二笔刷粒子密度", BrushOptionGroup.DUAL_STROKE, 1f..100f,
            { it.dual?.spray?.density ?: 1f }, { p, v -> p.dualSpray { (it ?: SpraySettings()).copy(density = v) } }),
        row("dualSprayBias", "Secondary spray bias", "第二笔刷喷洒偏差", BrushOptionGroup.DUAL_STROKE, -100f..100f,
            { it.dual?.spray?.bias ?: 0f }, { p, v -> p.dualSpray { (it ?: SpraySettings()).copy(bias = v) } }),
    )

    val all = tip + listOf(thicknessDirection, sizeOnScreen) + spray + dualSprayEnabled + dualSpray

    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val backend = CompiledBrushProgramV5.compile(preset).backend
        val stampOrWet = backend in setOf(RenderBackend.ASSET_STAMP, RenderBackend.PROCEDURAL_STAMP, RenderBackend.WET_PAINT)
        val imageTip = preset.tipTexture?.procedural == false
        val sprayOn = preset.stamp?.spray
        return (if (imageTip && stampOrWet) tip else emptyList()) +
            (if (stampOrWet) listOf(thicknessDirection) else emptyList()) +
            sizeOnScreen +
            (if (sprayOn != null) spray.filter { option ->
                when (option.id) {
                    "particleSizePressureMinimum" -> sprayOn.particleSizePressureEnabled
                    "particleDensityPressureMinimum" -> sprayOn.densityPressureEnabled
                    else -> true
                }
            } else emptyList()) +
            (if (preset.dual != null) listOf(dualSprayEnabled) + (if (preset.dual?.spray != null) dualSpray else emptyList()) else emptyList())
    }
}
