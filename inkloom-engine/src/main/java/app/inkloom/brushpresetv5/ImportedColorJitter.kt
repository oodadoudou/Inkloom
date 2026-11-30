package app.inkloom.brushpresetv5

import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import kotlin.math.abs

/**
 * Carries CSP Change brush tip color and Randomize per stroke into a V5 preset: hue in degrees,
 * saturation and value as fractions, and the sub colour mix. CSP stores signed amounts; the
 * jitter runs either way, so only their size counts. A switched-off group keeps its stale values
 * in the source and draws nothing.
 */
internal object ImportedColorJitter {
    private const val PERCENT = 100f

    fun of(source: ImportedBrush): ColorJitterSettings? {
        if (source.format != BrushFormat.SUT) return null
        val tip = source.colorJitterPerTipEnabled
        val stroke = source.colorJitterPerStrokeEnabled
        val settings = ColorJitterSettings(
            hueDegrees = if (tip) hue(source.colorJitterHueDegrees) else 0f,
            saturation = if (tip) fraction(source.colorJitterSaturation) else 0f,
            value = if (tip) fraction(source.colorJitterValue) else 0f,
            subColorMix = if (tip) source.colorJitterSubColorMix.coerceIn(0f, 1f) else 0f,
            strokeHueDegrees = if (stroke) hue(source.colorJitterStrokeHueDegrees) else 0f,
            strokeSaturation = if (stroke) fraction(source.colorJitterStrokeSaturation) else 0f,
            strokeValue = if (stroke) fraction(source.colorJitterStrokeValue) else 0f,
            strokeSubColorMix = if (stroke) source.colorJitterStrokeSubColorMix.coerceIn(0f, 1f) else 0f,
            target = source.colorJitterTarget.coerceIn(0, 2),
        )
        return settings.takeUnless { it.copy(target = 0) == ColorJitterSettings() }
    }

    /** CSP brushes imported before colour jitter executed: copy it into the stored preset once. */
    fun repair(source: ImportedBrush): ImportedBrush {
        val jitter = of(source) ?: return source
        val preset = BrushPresetV5Codec.decodeOrNull(source.v5PresetJson) ?: return source
        val stamp = preset.stamp ?: return source
        if (stamp.colorJitter != null) return source
        return source.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(stamp = stamp.copy(colorJitter = jitter))))
    }

    private fun hue(degrees: Float) = abs(degrees.takeIf(Float::isFinite) ?: 0f).coerceIn(0f, 180f)
    private fun fraction(percent: Float) = (abs(percent.takeIf(Float::isFinite) ?: 0f) / PERCENT).coerceIn(0f, 1f)
}
