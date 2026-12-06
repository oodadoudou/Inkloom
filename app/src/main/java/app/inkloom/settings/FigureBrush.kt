package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.StrokeSettings
import app.inkloom.brushpresetv5.TaperLengthMode
import app.inkloom.document.BrushAntiAlias
import kotlinx.serialization.Serializable

/** CSP's Starting and ending > Specify: by length, by a share of the line, or fading out from the start. */
@Serializable
enum class FigureTaper { LENGTH, PERCENTAGE, FADE }

/**
 * The Figure tool's own brush settings (CSP's Figure Tool property: Blending mode, Anti-aliasing,
 * Starting and ending, Sharpen corners, Vector magnet), laid over the brush the figure is drawn
 * with. Size and opacity are the tool's own already (kept per tool with each brush).
 */
@Serializable
data class FigureBrush(
    val blendMode: BrushBlendMode = BrushBlendMode.NORMAL,
    val antiAlias: Int = BrushAntiAlias.MEDIUM,
    val taper: FigureTaper = FigureTaper.LENGTH,
    val starting: Boolean = false,
    val ending: Boolean = false,
    /** By length: in brush-size pixels. */
    val startLength: Float = 20f,
    val endLength: Float = 20f,
    /** By percentage: a share of the line, 0..1. */
    val startShare: Float = .3f,
    val endShare: Float = .3f,
    val sharpenCorners: Boolean = false,
    val vectorMagnet: Boolean = false,
    val vectorMagnetStrength: Float = .3f,
) {
    fun normalized() = copy(
        antiAlias = BrushAntiAlias.normalize(antiAlias),
        startLength = startLength.finite(20f).coerceIn(1f, MAX_LENGTH),
        endLength = endLength.finite(20f).coerceIn(1f, MAX_LENGTH),
        startShare = startShare.finite(.3f).coerceIn(.01f, 1f),
        endShare = endShare.finite(.3f).coerceIn(.01f, 1f),
        vectorMagnetStrength = vectorMagnetStrength.finite(.3f).coerceIn(0f, 1f),
    )

    /** [preset] drawn as the Figure tool draws it. */
    fun applyTo(preset: BrushPresetV5): BrushPresetV5 {
        val stroke = preset.stroke ?: StrokeSettings()
        val byShare = taper == FigureTaper.PERCENTAGE
        return preset.copy(
            deposition = preset.deposition.copy(blendMode = blendMode),
            stroke = stroke.copy(
                // Fade runs from the start over the ending's length, as CSP's.
                taperStartEnabled = starting && taper != FigureTaper.FADE,
                taperEndEnabled = ending,
                taperStartLength = if (byShare) startShare else startLength,
                taperEndLength = if (byShare) endShare else endLength,
                taperMode = when (taper) {
                    FigureTaper.LENGTH -> TaperLengthMode.LENGTH
                    FigureTaper.PERCENTAGE -> TaperLengthMode.FRACTION
                    FigureTaper.FADE -> TaperLengthMode.FADE
                },
                postCorrectionSharpAngles = sharpenCorners,
                vectorMagnet = vectorMagnet,
                vectorMagnetStrength = vectorMagnetStrength,
            ),
        )
    }

    companion object {
        const val MAX_LENGTH = 1000f
        private fun Float.finite(fallback: Float) = if (isFinite()) this else fallback
    }
}
