package app.inkloom.brushpresetv5

import app.inkloom.document.BrushTaperMode
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/**
 * Carries decoded CSP and Procreate taper, post correction, speed-adjusted stabilization and speed
 * dynamics into a V5 preset. Values that would change nothing stay off.
 */
internal object ImportedStrokeShaping {
    private const val MILLIMETERS = 2
    private const val PIXELS_PER_MILLIMETER = 3.7795275f
    private const val MEANINGFUL = .0001f

    fun apply(source: ImportedBrush, base: StrokeSettings): StrokeSettings {
        // Native and factory brushes author these in the editor; only CSP and Procreate carry them in.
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
        // CSP "Fade" only shapes the end, measured from the start of the stroke.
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
        )
    }

    /** CSP's Random input for size, opacity and density, from the source effectors; null when none uses it. */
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
     * pressure were kept get them from their source once; the marker keeps later edits.
     */
    fun repairDynamics(source: ImportedBrush): ImportedBrush {
        if (source.format != BrushFormat.SUT) return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        if (app.inkloom.document.LegacyKeys.option(preset.engineOptions.values, DYNAMICS_REPAIR_KEY) != null) return source
        val repaired = withSourceDynamics(preset, source).let {
            it.copy(engineOptions = it.engineOptions.copy(values = it.engineOptions.values + (DYNAMICS_REPAIR_KEY to "1")))
        }
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(repaired))
    }

    /** [preset] with the source's Random, tilt and speed inputs and spray pressure. */
    fun withSourceDynamics(preset: BrushPresetV5, source: ImportedBrush): BrushPresetV5 {
        val opacity = source.opacitySecondaryDynamics
        val flow = source.flowSecondaryDynamics
        val dynamics = preset.dynamics.copy(
            random = random(source),
            tilt = preset.dynamics.tilt.copy(opacityEnabled = opacity.tiltEnabled, opacityMinimum = opacity.tiltMinimum.coerceIn(0f, 1f),
                flowEnabled = flow.tiltEnabled, flowMinimum = flow.tiltMinimum.coerceIn(0f, 1f)),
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
