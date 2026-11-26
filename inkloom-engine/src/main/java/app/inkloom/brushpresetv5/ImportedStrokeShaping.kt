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
        val mode = if (source.taperMode == BrushTaperMode.DISTANCE) TaperLengthMode.LENGTH else TaperLengthMode.FRACTION
        val opacity = taperOpacity(source)
        fun length(value: Float, unit: Int): Float = when {
            mode == TaperLengthMode.FRACTION -> value.coerceIn(0f, 1f)
            unit == MILLIMETERS -> value * PIXELS_PER_MILLIMETER
            else -> value
        }.coerceAtLeast(0f)
        fun meaningful(enabled: Boolean, value: Float, minimum: Float) =
            enabled && value > MEANINGFUL && (minimum < 1f - MEANINGFUL || opacity > MEANINGFUL)
        // CSP "Fade" only shapes the end; it reads as a share of the stroke.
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
            postCorrection = if (source.postCorrectionEnabled) source.postCorrection.coerceIn(0f, 1f) else 0f,
            postCorrectionSharpAngles = source.correctionSharpAngles,
            smoothingBySpeed = source.stabilizationBySpeed,
        )
    }

    fun velocity(source: ImportedBrush): VelocityMappings? {
        val size = source.sizeSecondaryDynamics
        val opacity = source.opacitySecondaryDynamics
        if (!size.velocityEnabled && !opacity.velocityEnabled) return null
        return VelocityMappings(
            enabled = size.velocityEnabled,
            minimum = size.velocityMinimum.coerceIn(0f, 1f),
            scale = (if (size.velocityEnabled) size.velocityScale else opacity.velocityScale).coerceIn(0f, 10f),
            curve = size.velocityCurve,
            opacityEnabled = opacity.velocityEnabled,
            opacityMinimum = opacity.velocityMinimum.coerceIn(0f, 1f),
            opacityCurve = opacity.velocityCurve,
        )
    }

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
