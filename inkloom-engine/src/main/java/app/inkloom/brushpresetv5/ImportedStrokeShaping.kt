package app.inkloom.brushpresetv5

import app.inkloom.document.BrushCurvePoint
import app.inkloom.document.BrushTaperMode
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/**
 * Carries decoded .sut and Procreate taper, post correction, speed-adjusted stabilization and speed
 * dynamics into a V5 preset. Values that would change nothing stay off.
 */
internal object ImportedStrokeShaping {
    private const val MILLIMETERS = 2
    private const val PIXELS_PER_MILLIMETER = 3.7795275f
    private const val MEANINGFUL = .0001f

    fun apply(source: ImportedBrush, base: StrokeSettings): StrokeSettings {
        // Native and factory brushes author these in the editor; only .sut and Procreate carry them in.
        if (source.format != BrushFormat.SUT && source.format != BrushFormat.PROCREATE) return base
        val mode = when (source.taperMode) {
            BrushTaperMode.DISTANCE -> TaperLengthMode.LENGTH
            BrushTaperMode.FADE -> TaperLengthMode.FADE
            else -> TaperLengthMode.FRACTION
        }
        val opacity = taperOpacity(source)
        fun length(value: Float, unit: Int): Float = when {
            mode == TaperLengthMode.FRACTION -> value.coerceIn(0f, 1f)
            unit == MILLIMETERS -> value * PIXELS_PER_MILLIMETER
            else -> value
        }.coerceAtLeast(0f)
        fun meaningful(enabled: Boolean, value: Float, minimum: Float) =
            enabled && value > MEANINGFUL && (minimum < 1f - MEANINGFUL || opacity > MEANINGFUL)
        // "Fade" only shapes the end, measured from the start of the stroke.
        val startEnabled = source.taperMode != BrushTaperMode.FADE &&
            meaningful(source.taperStartEnabled, source.taperStartLength, source.taperStartMinimum)
        val endEnabled = meaningful(source.taperEndEnabled, source.taperEndLength, source.taperEndMinimum)
        return base.copy(
            taperMode = mode,
            taperStartEnabled = startEnabled,
            taperStartLength = length(source.taperStartLength, source.taperStartLengthUnit),
            taperStartMinimum = source.taperStartMinimum.coerceIn(0f, 1f),
            taperEndEnabled = endEnabled,
            taperEndLength = length(source.taperEndLength, source.taperEndLengthUnit),
            taperEndMinimum = source.taperEndMinimum.coerceIn(0f, 1f),
            taperOpacity = opacity,
            postCorrection = source.postCorrection.coerceIn(0f, 1f),
            postCorrectionEnabled = source.postCorrectionEnabled,
            postCorrectionBezier = source.postCorrectionBezier,
            postCorrectionSharpAngles = source.correctionSharpAngles,
            smoothingBySpeed = source.stabilizationBySpeed,
            // .sut FlickerReductionBySpeedType: 0 Increase when drawing slowly, 1 Reduce when drawing quickly.
            smoothingSpeedMode = if (source.stabilizationBySpeedMode == 0) SpeedStabilizationMode.MORE_WHEN_SLOW else SpeedStabilizationMode.LESS_WHEN_FAST,
            postCorrectionBySpeed = source.postCorrectionEnabled && source.postCorrectionAdjustBySpeed,
            postCorrectionByScale = source.postCorrectionEnabled && source.postCorrectionAdjustByScale,
        )
    }

    fun velocity(source: ImportedBrush): VelocityMappings? {
        val size = source.sizeSecondaryDynamics
        val opacity = source.opacitySecondaryDynamics
        val flow = source.flowSecondaryDynamics
        if (!size.velocityEnabled && !opacity.velocityEnabled && !flow.velocityEnabled) return null
        return VelocityMappings(
            enabled = size.velocityEnabled,
            minimum = size.velocityMinimum.coerceIn(0f, 1f),
            scale = (if (size.velocityEnabled) size.velocityScale else opacity.velocityScale).coerceIn(0f, 10f),
            curve = size.velocityCurve,
            opacityEnabled = opacity.velocityEnabled,
            opacityMinimum = opacity.velocityMinimum.coerceIn(0f, 1f),
            opacityCurve = opacity.velocityCurve,
            flowEnabled = flow.velocityEnabled,
            flowMinimum = flow.velocityMinimum.coerceIn(0f, 1f),
            flowCurve = flow.velocityCurve,
        )
    }

    /** Random input for size, opacity and density, from the source effectors; null when none uses it. */
    fun random(source: ImportedBrush): RandomMappings? {
        val size = source.sizeSecondaryDynamics
        val opacity = source.opacitySecondaryDynamics
        val flow = source.flowSecondaryDynamics
        if (!size.randomEnabled && !opacity.randomEnabled && !flow.randomEnabled) return null
        return RandomMappings(size.randomEnabled, size.randomMinimum.coerceIn(0f, 1f), opacity.randomEnabled,
            opacity.randomMinimum.coerceIn(0f, 1f), flow.randomEnabled, flow.randomMinimum.coerceIn(0f, 1f))
    }

    /**
     * Brushes imported before Random, tilt-driven opacity and density, speed-driven density and spray
     * pressure were kept get them from their source once; the marker keeps later edits. A later reader
     * (parser 43) also found the speed graph and the inputs of newer .sut files, which the saved
     * settings take once too.
     */
    fun repairDynamics(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        val done = app.inkloom.document.LegacyKeys.option(preset.engineOptions.values, DYNAMICS_REPAIR_KEY)
        val readAgain = source.parserVersion >= app.inkloom.importer.SutBrushParser.FULL_IMAGES_VERSION
        if (done == DYNAMICS_CURRENT || done != null && !readAgain) return source
        val repaired = (if (done == null) withSourceDynamics(preset, source) else preset)
            .let { if (readAgain) withInputsReadAgain(it, source) else it }
            .let { it.copy(engineOptions = it.engineOptions.copy(
                values = it.engineOptions.values + (DYNAMICS_REPAIR_KEY to if (readAgain) DYNAMICS_CURRENT else "1"))) }
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(repaired))
    }

    /**
     * [preset] with the speed graph and the pressure and tilt graphs as the lines they draw, unless the
     * user changed them, and, where no input at all was read before, every input of the source.
     */
    private fun withInputsReadAgain(preset: BrushPresetV5, source: ImportedBrush): BrushPresetV5 {
        val sourcePreset = BrushPresetV5Import.fromDecodedSource(source)
        val read = sourcePreset.dynamics
        val saved = preset.dynamics
        val unread = !saved.pressure.widthEnabled && !saved.pressure.depositionEnabled && !saved.pressure.flowEnabled &&
            !saved.tilt.widthEnabled && !saved.tilt.opacityEnabled && !saved.tilt.flowEnabled && saved.velocity == null && saved.random == null
        fun graph(saved: List<BrushCurvePoint>, read: List<BrushCurvePoint>) =
            if (sameLine(app.inkloom.importer.SutEffector.drawn(saved), read)) read else saved
        val spray = preset.stamp?.spray
        val dual = preset.dual
        val sourceDual = sourcePreset.dual
        val wet = preset.wetMix
        return preset.copy(
            stamp = if (spray == null) preset.stamp else preset.stamp.copy(spray = particles(spray, sourcePreset.stamp?.spray, source.defaultSize).copy(
                particleSizePressureCurve = spray.particleSizePressureCurve.ifEmpty { source.sprayParticleSizePressureCurve },
                densityPressureCurve = spray.densityPressureCurve.ifEmpty { source.sprayDensityPressureCurve })),
            wetMix = if (wet?.mixMode == null) wet else wet.copy(
                amountPressureCurve = wet.amountPressureCurve.ifEmpty { source.colorMixPressureCurve },
                densityPressureCurve = wet.densityPressureCurve.ifEmpty { source.paintMixPressureCurve }),
            dual = if (dual == null || sourceDual == null) dual else dual.copy(
                sizeScale = followed(dual.sizeScale * 100f, sourceDual.sizeScale * 100f, source.defaultSize) / 100f,
                spray = dual.spray?.let { particles(it, sourceDual.spray, source.defaultSize * sourceDual.sizeScale) }),
            dynamics = if (unread) saved.copy(pressure = read.pressure, tilt = read.tilt, velocity = read.velocity, random = read.random)
            else saved.copy(
                pressure = saved.pressure.copy(widthCurve = graph(saved.pressure.widthCurve, read.pressure.widthCurve),
                    depositionCurve = graph(saved.pressure.depositionCurve, read.pressure.depositionCurve),
                    flowCurve = graph(saved.pressure.flowCurve, read.pressure.flowCurve)),
                tilt = saved.tilt.copy(widthCurve = graph(saved.tilt.widthCurve, read.tilt.widthCurve),
                    opacityCurve = saved.tilt.opacityCurve.ifEmpty { read.tilt.opacityCurve },
                    flowCurve = saved.tilt.flowCurve.ifEmpty { read.tilt.flowCurve }, neutralWithoutTilt = true),
                velocity = saved.velocity?.let { velocity -> read.velocity?.let { graph -> velocity.copy(
                curve = velocity.curve.ifEmpty { graph.curve }, opacityCurve = velocity.opacityCurve.ifEmpty { graph.opacityCurve },
                flowCurve = velocity.flowCurve.ifEmpty { graph.flowCurve }) } ?: velocity }))
    }

    /** Sizes that follow the brush were read as percent though the file keeps pixels; [saved] gets [read] unless the user changed it. */
    private fun followed(saved: Float, read: Float, base: Float): Float =
        if (kotlin.math.abs(saved - (read / 100f * base).coerceIn(1f, 800f)) < .05f || base >= 400f && saved >= read * 4f) read else saved

    private fun particles(saved: SpraySettings, read: SpraySettings?, base: Float): SpraySettings = sized(saved, read, base)
        .copy(densityIsCount = true)

    private fun sized(saved: SpraySettings, read: SpraySettings?, base: Float): SpraySettings = when {
        read == null || !saved.particleSizeTracksBrush -> saved
        read.particleSizeTracksBrush -> saved.copy(particleSize = followed(saved.particleSize, read.particleSize, base))
        kotlin.math.abs(saved.particleSize - read.particleSize) < .05f -> saved.copy(particleSizeTracksBrush = false)
        else -> saved
    }

    private fun sameLine(a: List<BrushCurvePoint>, b: List<BrushCurvePoint>) = a.size == b.size &&
        a.indices.all { kotlin.math.abs(a[it].x - b[it].x) < .001f && kotlin.math.abs(a[it].y - b[it].y) < .001f }

    /** [preset] with the source's Random, tilt and speed inputs and spray pressure. */
    fun withSourceDynamics(preset: BrushPresetV5, source: ImportedBrush): BrushPresetV5 {
        val opacity = source.opacitySecondaryDynamics
        val flow = source.flowSecondaryDynamics
        val dynamics = preset.dynamics.copy(
            random = random(source),
            tilt = preset.dynamics.tilt.copy(opacityEnabled = opacity.tiltEnabled, opacityMinimum = opacity.tiltMinimum.coerceIn(0f, 1f),
                flowEnabled = flow.tiltEnabled, flowMinimum = flow.tiltMinimum.coerceIn(0f, 1f),
                opacityCurve = opacity.tiltCurve, flowCurve = flow.tiltCurve, neutralWithoutTilt = true),
            velocity = velocity(source) ?: preset.dynamics.velocity,
        )
        val stamp = preset.stamp?.let { stamp ->
            stamp.copy(spray = stamp.spray?.copy(
                particleSizePressureEnabled = source.sprayParticleSizePressureEnabled,
                particleSizePressureMinimum = source.sprayParticleSizePressureMinimum.coerceIn(0f, 1f),
                densityPressureEnabled = source.sprayDensityPressureEnabled,
                densityPressureMinimum = source.sprayDensityPressureMinimum.coerceIn(0f, 1f),
            ))
        }
        return preset.copy(dynamics = dynamics, stamp = stamp)
    }

    const val DYNAMICS_REPAIR_KEY = "repair.dynamics"
    const val DYNAMICS_CURRENT = "2"

    /** Brushes imported before taper executed were stored with it off; switch it on once from the source fields. */
    fun repair(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT && source.format != BrushFormat.PROCREATE) return source
        val encoded = source.v5PresetJson ?: return source
        if (encoded.contains("\"taperMode\"")) return source
        val preset = BrushPresetV5Codec.decodeOrNull(encoded) ?: return source
        val repaired = preset.copy(
            stroke = apply(source, preset.stroke ?: StrokeSettings()),
            dynamics = preset.dynamics.copy(velocity = preset.dynamics.velocity ?: velocity(source)),
        )
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(repaired))
    }

    private fun taperOpacity(source: ImportedBrush): Float {
        if (source.format != BrushFormat.PROCREATE) return 0f
        val taper = source.procreateTaper
        val pressure = taper.pressureSize > MEANINGFUL || taper.pressureOpacity > MEANINGFUL
        return (if (pressure) taper.pressureOpacity else taper.touchOpacity).coerceIn(0f, 1f)
    }
}
