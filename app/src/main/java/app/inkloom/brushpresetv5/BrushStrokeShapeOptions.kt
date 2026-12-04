package app.inkloom.brushpresetv5

/** Editor options for taper, post correction, speed-adjusted stabilization and speed dynamics. */
internal object BrushStrokeShapeOptions {
    val chinese = mutableMapOf<String, String>()
    private const val DEFAULT_TAPER_PIXELS = 40f
    private val PIXEL_LENGTH = 1f..400f
    private val SHARE_LENGTH = .01f..1f

    private fun stroke(
        id: String, en: String, zh: String, range: ClosedFloatingPointRange<Float>, default: Float,
        get: (StrokeSettings) -> Float, set: (StrokeSettings, Float) -> StrokeSettings,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, BrushOptionGroup.STROKE, range, default, null,
            { get(it.stroke ?: StrokeSettings()) }, { p, v -> p.copy(stroke = set(p.stroke ?: StrokeSettings(), v)) })
    }

    private fun speed(
        id: String, en: String, zh: String, default: Float,
        get: (VelocityMappings) -> Float, set: (VelocityMappings, Float) -> VelocityMappings,
    ): BrushOptionDescriptor {
        chinese[id] = zh
        return BrushOptionDescriptor(id, en, BrushOptionGroup.PRESSURE, 0f..1f, default, null,
            { get(it.dynamics.velocity ?: VelocityMappings()) },
            { p, v -> p.copy(dynamics = p.dynamics.copy(velocity = set(p.dynamics.velocity ?: VelocityMappings(), v))) })
    }

    /** A pixel taper switched on with a share-sized length gets a visible default. */
    private fun visibleLength(stroke: StrokeSettings, length: Float) =
        if (stroke.taperMode == TaperLengthMode.LENGTH && length < PIXEL_LENGTH.start) DEFAULT_TAPER_PIXELS else length

    private fun lengths(range: ClosedFloatingPointRange<Float>) = listOf(
        stroke("taperStartLength", "Start length", "起笔长度", range, range.start,
            { it.taperStartLength }, { s, v -> s.copy(taperStartLength = v) }),
        stroke("taperEndLength", "End length", "收笔长度", range, range.start,
            { it.taperEndLength }, { s, v -> s.copy(taperEndLength = v) }),
    )

    private val switches = listOf(
        stroke("taperStartEnabled", "Taper Start", "起笔渐细", 0f..1f, 0f,
            { if (it.taperStartEnabled) 1f else 0f },
            { s, v -> s.copy(taperStartEnabled = v >= .5f, taperStartLength = visibleLength(s, s.taperStartLength)) }),
        stroke("taperEndEnabled", "Taper End", "收笔渐细", 0f..1f, 0f,
            { if (it.taperEndEnabled) 1f else 0f },
            { s, v -> s.copy(taperEndEnabled = v >= .5f, taperEndLength = visibleLength(s, s.taperEndLength)) }),
    )

    /** CSP's How to specify: Length, Percentage or Fade. */
    private val taperMode = stroke("taperMode", "How to specify", "指定方法", 0f..2f, 0f,
        { when (it.taperMode) { TaperLengthMode.LENGTH -> 0f; TaperLengthMode.FRACTION -> 1f; TaperLengthMode.FADE -> 2f } },
        { s, v ->
            val mode = when (v.toInt()) { 1 -> TaperLengthMode.FRACTION; 2 -> TaperLengthMode.FADE; else -> TaperLengthMode.LENGTH }
            val pixels = mode != TaperLengthMode.FRACTION
            fun fit(length: Float) = if (pixels && length < PIXEL_LENGTH.start) DEFAULT_TAPER_PIXELS else if (!pixels) length.coerceIn(SHARE_LENGTH) else length
            s.copy(taperMode = mode, taperStartLength = fit(s.taperStartLength), taperEndLength = fit(s.taperEndLength))
        })

    private fun target(id: String, en: String, zh: String, get: (TaperTargets) -> Float, set: (TaperTargets, Float) -> TaperTargets) =
        stroke(id, en, zh, 0f..1f, 0f, { get(it.taperTargets) }, { s, v -> s.copy(taperTargets = set(s.taperTargets, v)) })

    private fun switch(id: String, en: String, zh: String, get: (TaperTargets) -> Boolean, set: (TaperTargets, Boolean) -> TaperTargets) =
        target(id, en, zh, { if (get(it)) 1f else 0f }, { t, v -> set(t, v >= .5f) })

    private fun dual(id: String, en: String, zh: String, get: (DualTaperTargets) -> Float?, set: (DualTaperTargets, Float?) -> DualTaperTargets) = listOf(
        target("taperDual${id}Enabled", en, zh, { if (it.dual?.let(get) != null) 1f else 0f },
            { t, v -> t.withDual { d -> set(d, if (v >= .5f) get(d) ?: 0f else null) } }),
        target("taperDual${id}Minimum", "$en minimum", "${zh}最小值", { it.dual?.let(get) ?: 0f },
            { t, v -> t.withDual { d -> if (get(d) != null) set(d, v) else d } }),
    )

    private fun TaperTargets.withDual(change: (DualTaperTargets) -> DualTaperTargets) =
        copy(dual = change(dual ?: DualTaperTargets()).takeIf { it.any })

    /** CSP's Starting and ending targets, each with its minimum while on; brush size keeps Tip size. */
    private val targets = listOf(
        switch("taperSizeEnabled", "Brush size", "画笔尺寸", { it.size }, { t, v -> t.copy(size = v) }),
        switch("taperDensityEnabled", "Brush density", "画笔浓度", { it.density }, { t, v -> t.copy(density = v) }),
        target("taperDensityMinimum", "Density minimum", "浓度最小值", { it.densityMinimum }, { t, v -> t.copy(densityMinimum = v) }),
        switch("taperGapEnabled", "Gap", "间隔", { it.gap }, { t, v -> t.copy(gap = v) }),
        target("taperGapMinimum", "Gap minimum", "间隔最小值", { it.gapMinimum }, { t, v -> t.copy(gapMinimum = v) }),
        switch("taperThicknessEnabled", "Thickness", "厚度", { it.thickness }, { t, v -> t.copy(thickness = v) }),
        target("taperThicknessMinimum", "Thickness minimum", "厚度最小值", { it.thicknessMinimum }, { t, v -> t.copy(thicknessMinimum = v) }),
        switch("taperParticleSizeEnabled", "Particle size", "粒子尺寸", { it.particleSize }, { t, v -> t.copy(particleSize = v) }),
        target("taperParticleSizeMinimum", "Particle size minimum", "粒子尺寸最小值", { it.particleSizeMinimum }, { t, v -> t.copy(particleSizeMinimum = v) }),
        switch("taperParticleDensityEnabled", "Particle density", "粒子密度", { it.particleDensity }, { t, v -> t.copy(particleDensity = v) }),
        target("taperParticleDensityMinimum", "Particle density minimum", "粒子密度最小值", { it.particleDensityMinimum }, { t, v -> t.copy(particleDensityMinimum = v) }),
        switch("taperTextureDensityEnabled", "Texture density", "纹理浓度", { it.textureDensity }, { t, v -> t.copy(textureDensity = v) }),
        target("taperTextureDensityMinimum", "Texture density minimum", "纹理浓度最小值", { it.textureDensityMinimum }, { t, v -> t.copy(textureDensityMinimum = v) }),
        // Not in CSP: shown only to switch off on brushes that already have it.
        switch("taperOpacityEnabled", "Opacity", "不透明度", { it.opacity }, { t, v -> t.copy(opacity = v) }),
        target("taperOpacityMinimum", "Opacity minimum", "不透明度最小值", { it.opacityMinimum }, { t, v -> t.copy(opacityMinimum = v) }),
    ) + dual("Size", "Dual brush size", "双重画笔尺寸", { it.size }, { d, v -> d.copy(size = v) }) +
        dual("Density", "Dual brush density", "双重画笔浓度", { it.density }, { d, v -> d.copy(density = v) }) +
        dual("Gap", "Dual gap", "双重画笔间隔", { it.gap }, { d, v -> d.copy(gap = v) }) +
        dual("Thickness", "Dual thickness", "双重画笔厚度", { it.thickness }, { d, v -> d.copy(thickness = v) }) +
        dual("ParticleSize", "Dual particle size", "双重画笔粒子尺寸", { it.particleSize }, { d, v -> d.copy(particleSize = v) }) +
        dual("ParticleDensity", "Dual particle density", "双重画笔粒子密度", { it.particleDensity }, { d, v -> d.copy(particleDensity = v) }) +
        dual("TextureDensity", "Dual texture density", "双重画笔纹理浓度", { it.textureDensity }, { d, v -> d.copy(textureDensity = v) }) +
        stroke("taperBySpeedEnabled", "By speed", "根据速度", 0f..1f, 0f, { if (it.taperBySpeed) 1f else 0f }, { s, v -> s.copy(taperBySpeed = v >= .5f) })

    /** CSP's Brush size > At least 1 pixel. */
    private val atLeastOnePixel = stroke("atLeastOnePixelEnabled", "At least 1 pixel", "至少 1 像素", 0f..1f, 0f,
        { if (it.atLeastOnePixel) 1f else 0f }, { s, v -> s.copy(atLeastOnePixel = v >= .5f) })

    private val taperShape = listOf(
        stroke("taperTip", "Tip size", "笔尖大小", 0f..1f, 0f,
            { it.taperStartMinimum }, { s, v -> s.copy(taperStartMinimum = v, taperEndMinimum = v) }),
        stroke("taperOpacity", "Tip fade", "笔尖淡出", 0f..1f, 0f,
            { it.taperOpacity }, { s, v -> s.copy(taperOpacity = v) }),
    )

    private val bySpeed = stroke("smoothingBySpeedEnabled", "Adjust by speed", "根据速度调整", 0f..1f, 0f,
        { if (it.smoothingBySpeed) 1f else 0f }, { s, v -> s.copy(smoothingBySpeed = v >= .5f) })

    /** CSP's Stabilization mode, shown while Adjust by speed is on. */
    private val speedMode = stroke("smoothingSpeedMode", "Stabilization mode", "防抖模式", 0f..1f, 1f,
        { it.smoothingSpeedMode.ordinal.toFloat() },
        { s, v -> s.copy(smoothingSpeedMode = SpeedStabilizationMode.entries[v.toInt().coerceIn(SpeedStabilizationMode.entries.indices)]) })

    private val correction = listOf(
        stroke("postCorrectionEnabled", "Post correction", "后期修正", 0f..1f, 1f,
            { if (it.postCorrectionEnabled) 1f else 0f }, { s, v -> s.copy(postCorrectionEnabled = v >= .5f) }),
        stroke("postCorrection", "Post correction level", "后期修正强度", 0f..1f, 0f,
            { it.postCorrection }, { s, v -> s.copy(postCorrection = v) }),
        stroke("postCorrectionBySpeedEnabled", "Adjust by speed", "根据速度调整", 0f..1f, 0f,
            { if (it.postCorrectionBySpeed) 1f else 0f }, { s, v -> s.copy(postCorrectionBySpeed = v >= .5f) }),
        stroke("postCorrectionByScaleEnabled", "Adjust by scale", "根据显示倍率调整", 0f..1f, 0f,
            { if (it.postCorrectionByScale) 1f else 0f }, { s, v -> s.copy(postCorrectionByScale = v >= .5f) }),
        stroke("postCorrectionBezierEnabled", "Bezier curve", "贝塞尔曲线", 0f..1f, 0f,
            { if (it.postCorrectionBezier) 1f else 0f }, { s, v -> s.copy(postCorrectionBezier = v >= .5f) }),
        stroke("postCorrectionSharpEnabled", "Sharpen corners", "使边角锐利", 0f..1f, 0f,
            { if (it.postCorrectionSharpAngles) 1f else 0f }, { s, v -> s.copy(postCorrectionSharpAngles = v >= .5f) }),
    )

    /** CSP's Enable snapping and Vector magnet, kept by each sub tool. */
    private val snapping = listOf(
        stroke("snappingEnabled", "Enable snapping", "启用吸附", 0f..1f, 1f,
            { if (it.snapping) 1f else 0f }, { s, v -> s.copy(snapping = v >= .5f) }),
        stroke("vectorMagnetEnabled", "Vector magnet", "矢量吸附", 0f..1f, 0f,
            { if (it.vectorMagnet) 1f else 0f }, { s, v -> s.copy(vectorMagnet = v >= .5f) }),
        stroke("vectorMagnetStrength", "Magnet strength", "吸附强度", 0f..1f, .5f,
            { it.vectorMagnetStrength }, { s, v -> s.copy(vectorMagnetStrength = v.coerceIn(0f, 1f)) }),
    )

    private val speed = listOf(
        speed("speedSizeEnabled", "Speed → Size", "速度控制大小", 0f, { if (it.enabled) 1f else 0f }, { m, v -> m.copy(enabled = v >= .5f) }),
        speed("speedSizeMinimum", "Speed size minimum", "速度最小大小", 0f, { it.minimum }, { m, v -> m.copy(minimum = v) }),
        speed("speedOpacityEnabled", "Speed → Opacity", "速度控制不透明度", 0f,
            { if (it.opacityEnabled) 1f else 0f }, { m, v -> m.copy(opacityEnabled = v >= .5f) }),
        speed("speedOpacityMinimum", "Speed opacity minimum", "速度最低不透明度", 0f,
            { it.opacityMinimum }, { m, v -> m.copy(opacityMinimum = v) }),
    )

    val all: List<BrushOptionDescriptor> = listOf(bySpeed, speedMode) + snapping + switches + lengths(SHARE_LENGTH) + taperShape + correction + speed +
        listOf(taperMode, atLeastOnePixel) + targets

    /** Lengths read in reference pixels or as a share of the stroke, matching the preset's taper mode. */
    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val stroke = preset.stroke ?: StrokeSettings()
        val taperOn = stroke.taperStartEnabled || stroke.taperEndEnabled
        val range = if (stroke.taperMode != TaperLengthMode.FRACTION) PIXEL_LENGTH else SHARE_LENGTH
        val fade = stroke.taperMode == TaperLengthMode.FADE
        val lengthOptions = lengths(range).filter {
            (it.id == "taperStartLength" && stroke.taperStartEnabled && !fade) || (it.id == "taperEndLength" && stroke.taperEndEnabled)
        }
        val velocity = preset.dynamics.velocity ?: VelocityMappings()
        val hidden = buildSet {
            if (stroke.postCorrection <= 0f) addAll(listOf("postCorrectionSharpEnabled", "postCorrectionBySpeedEnabled", "postCorrectionByScaleEnabled"))
            if (stroke.smoothing <= 0f) add("smoothingBySpeedEnabled")
            if (stroke.smoothing <= 0f || !stroke.smoothingBySpeed) add("smoothingSpeedMode")
            if (!stroke.vectorMagnet) add("vectorMagnetStrength")
            if (!velocity.enabled) add("speedSizeMinimum")
            if (!velocity.opacityEnabled) add("speedOpacityMinimum")
            // Fade has no starting (CSP).
            if (fade) add("taperStartEnabled")
            val t = stroke.taperTargets
            if (!t.opacity) addAll(listOf("taperOpacityEnabled", "taperOpacityMinimum"))
            if (!t.density) add("taperDensityMinimum")
            if (!t.thickness) add("taperThicknessMinimum")
            if (!t.gap) add("taperGapMinimum")
            if (!t.particleSize) add("taperParticleSizeMinimum")
            if (!t.particleDensity) add("taperParticleDensityMinimum")
            if (!t.textureDensity) add("taperTextureDensityMinimum")
            val dual = t.dual
            listOf<Pair<String, Float?>>("Size" to dual?.size, "Density" to dual?.density, "Gap" to dual?.gap, "Thickness" to dual?.thickness,
                "ParticleSize" to dual?.particleSize, "ParticleDensity" to dual?.particleDensity, "TextureDensity" to dual?.textureDensity,
            ).forEach { (id, minimum) ->
                if (preset.dual == null) add("taperDual${id}Enabled")
                if (preset.dual == null || minimum == null) add("taperDual${id}Minimum")
            }
            if (!stroke.taperTargets.size) add("taperTip")
        }
        val taperRows = if (taperOn) listOf(taperMode) + taperShape + targets else emptyList()
        return (listOf(bySpeed, speedMode) + switches + lengthOptions + taperRows + correction + speed + atLeastOnePixel + snapping)
            .filterNot { it.id in hidden }
    }
}
