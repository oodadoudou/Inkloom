package app.inkloom.brushpresetv5

/** Only offers material controls for material blocks that the source preset actually owns. */
internal object BrushMaterialOptions {
    /** The texture modes in .sut order (TextureComposite codes). */
    val TEXTURE_MODES: List<Int> = app.inkloom.document.TextureComposite.documentedModes

    private fun grain(id: String, label: String, range: ClosedFloatingPointRange<Float>,
        get: (TextureGrainSettings) -> Float, set: (TextureGrainSettings, Float) -> TextureGrainSettings) =
        BrushOptionDescriptor(id, label, BrushOptionGroup.PAPER, range, range.start, null,
            get = { get(requireNotNull(it.textureGrain)) },
            set = { preset, value -> preset.copy(textureGrain = set(requireNotNull(preset.textureGrain), value)) })

    private fun wet(id: String, label: String, get: (WetMixSettings) -> Float,
        set: (WetMixSettings, Float) -> WetMixSettings) =
        BrushOptionDescriptor(id, label, BrushOptionGroup.WET_MIX, 0f..1f, 0f, null,
            get = { get(requireNotNull(it.wetMix)) },
            set = { preset, value -> preset.copy(wetMix = set(requireNotNull(preset.wetMix), value)) })

    val grain = listOf(
        grain("textureDepth", "Depth", 0f..1f, { it.density }, { p, v -> p.copy(density = v) }),
        grain("textureScale", "Scale", 1f..4000f, { it.scale }, { p, v -> p.copy(scale = v) }),
        grain("textureMovement", "Movement", 0f..1f, { it.movement }, { p, v -> p.copy(movement = v) }),
        grain("textureZoom", "Zoom", 0f..1f, { it.zoom }, { p, v -> p.copy(zoom = v) }),
        grain("textureRotation", "Rotation", -180f..180f, { it.rotationDegrees }, { p, v -> p.copy(rotationDegrees = v) }),
        grain("textureBrightness", "Brightness", -100f..100f, { it.brightness }, { p, v -> p.copy(brightness = v) }),
        grain("textureContrast", "Contrast", -100f..100f, { it.contrast }, { p, v -> p.copy(contrast = v) }),
        grain("textureReverseEnabled", "Invert texture", 0f..1f, { if (it.reversed) 1f else 0f }, { p, v -> p.copy(reversed = v >= .5f) }),
        grain("textureEmphasizeEnabled", "Emphasize texture", 0f..1f, { if (it.emphasized) 1f else 0f }, { p, v -> p.copy(emphasized = v >= .5f) }),
        grain("textureOffsetJitterEnabled", "Offset jitter", 0f..1f, { if (it.offsetJitter) 1f else 0f }, { p, v -> p.copy(offsetJitter = v >= .5f) }),
        grain("textureMode", "Texture mode", 0f..(TEXTURE_MODES.size - 1).toFloat(),
            { TEXTURE_MODES.indexOf(it.mode).coerceAtLeast(0).toFloat() },
            { p, v -> p.copy(mode = TEXTURE_MODES[v.toInt().coerceIn(TEXTURE_MODES.indices)]) }),
        grain("texturePerPlotEnabled", "Apply by each plot", 0f..1f, { if (it.perPlot) 1f else 0f }, { p, v -> p.copy(perPlot = v >= .5f) }),
    )
    val wet = listOf(
        wet("wetDilution", "Dilution", { it.dilution }, { p, v -> p.copy(dilution = v) }),
        wet("wetCharge", "Charge", { it.charge }, { p, v -> p.copy(charge = v) }),
        wet("wetAttack", "Attack", { it.attack }, { p, v -> p.copy(attack = v) }),
        wet("wetPull", "Pull", { it.pull }, { p, v -> p.copy(pull = v) }),
    )
    private fun mixOption(id: String, label: String, range: ClosedFloatingPointRange<Float>, get: (WetMixSettings) -> Float,
        set: (WetMixSettings, Float) -> WetMixSettings) =
        BrushOptionDescriptor(id, label, BrushOptionGroup.WET_MIX, range, range.start, null,
            get = { get(requireNotNull(it.wetMix)) },
            set = { preset, value -> preset.copy(wetMix = set(requireNotNull(preset.wetMix), value)) })

    private fun flag(value: Float) = value >= .5f
    private fun Boolean.value() = if (this) 1f else 0f

    /** Ink > Color mixing, for brushes that mix colour. */
    val colorMixing = listOf(
        mixOption("colorMixMode", "Color mixing", 0f..PAINT_BLEND.toFloat(), { (it.mixMode ?: 0).toFloat() },
            { p, v -> p.copy(mixMode = v.toInt().coerceIn(0, PAINT_BLEND)) }),
        mixOption("paintAmount", "Amount of paint", 0f..1f, { it.amountOfPaint }, { p, v -> p.copy(amountOfPaint = v) }),
        mixOption("paintDensity", "Density of paint", 0f..1f, { it.densityOfPaint }, { p, v -> p.copy(densityOfPaint = v) }),
        mixOption("colorStretch", "Color stretch", 0f..1f, { it.colorStretch }, { p, v -> p.copy(colorStretch = v) }),
        mixOption("blurAutomaticEnabled", "Automatic blur", 0f..1f, { it.blurAutomatic.value() }, { p, v -> p.copy(blurAutomatic = flag(v)) }),
        mixOption("blurIntensity", "Intensity of blur", 0f..100f, { it.blurPixels }, { p, v -> p.copy(blurPixels = v) }),
        mixOption("mixingMode", "Mixing mode", 0f..1f, { it.perceptual.value() }, { p, v -> p.copy(perceptual = flag(v)) }),
        mixOption("paintBlending", "Blending", 0f..1f, { it.blending }, { p, v -> p.copy(blending = v) }),
        mixOption("paintWater", "Water", 0f..1f, { it.water }, { p, v -> p.copy(water = v) }),
        mixOption("paintPersistence", "Persistence", 0f..1f, { it.persistence }, { p, v -> p.copy(persistence = v) }),
        mixOption("keepOpacityEnabled", "Keep opacity", 0f..1f, { it.keepOpacity.value() }, { p, v -> p.copy(keepOpacity = flag(v)) }),
        mixOption("blendingPressureEnabled", "Pressure drives blending", 0f..1f, { it.blendingByPressure.value() },
            { p, v -> p.copy(blendingByPressure = flag(v)) }),
        mixOption("paintMixMode", "Paint mode", 0f..app.inkloom.document.PaintMixMode.MULTIPLY.toFloat(), { it.paintMode.toFloat() },
            { p, v -> p.copy(paintMode = app.inkloom.document.PaintMixMode.normalize(v.toInt())) }),
        mixOption("waterPressureEnabled", "Pressure drives water", 0f..1f, { it.waterByPressure.value() },
            { p, v -> p.copy(waterByPressure = flag(v)) }),
        mixOption("blurPressure", "Blur pressure", 0f..1f, { it.blurPressure }, { p, v -> p.copy(blurPressure = v.coerceIn(0f, 1f)) }),
    )

    private const val PAINT_BLEND = app.inkloom.document.ColorMixMode.PAINT_BLEND
    private val paintBlendRows = setOf("paintBlending", "paintWater", "paintPersistence", "keepOpacityEnabled", "blendingPressureEnabled",
        "paintMixMode", "waterPressureEnabled", "blurPressure")
    private val amountRows = setOf("paintAmount", "paintDensity", "colorStretch")

    /**
     * The Color mixing rows a brush shows: Density only outside Smear, blur only in Running color;
     * Paint blend shows its own four values in place of Amount, Density and Color stretch.
     */
    private fun colorMixingFor(wet: WetMixSettings): List<BrushOptionDescriptor> = colorMixing.filter { option ->
        val paintBlend = wet.mixMode == PAINT_BLEND
        when (option.id) {
            in paintBlendRows -> paintBlend
            in amountRows -> !paintBlend && (option.id != "paintDensity" || wet.mixMode != app.inkloom.document.ColorMixMode.SMEAR)
            "mixingMode" -> !paintBlend
            "blurAutomaticEnabled" -> wet.mixMode == app.inkloom.document.ColorMixMode.RUNNING_COLOR
            "blurIntensity" -> wet.mixMode == app.inkloom.document.ColorMixMode.RUNNING_COLOR && !wet.blurAutomatic
            else -> true
        }
    }

    val all = grain + wet + colorMixing

    fun forPreset(preset: BrushPresetV5): List<BrushOptionDescriptor> {
        val backend = CompiledBrushProgramV5.compile(preset).backend
        val hasGrainConsumer = backend in setOf(RenderBackend.ASSET_STAMP, RenderBackend.PROCEDURAL_STAMP, RenderBackend.WET_PAINT)
        return (if (preset.textureGrain != null && hasGrainConsumer) grain else emptyList()) +
            (preset.wetMix?.takeIf { backend == RenderBackend.WET_PAINT && preset.dual == null }?.let { mix ->
                if (mix.mixMode != null) colorMixingFor(mix) else wet
            } ?: emptyList())
    }
}
