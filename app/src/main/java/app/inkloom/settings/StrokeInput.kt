package app.inkloom.settings

import kotlinx.serialization.Serializable

/** The tools drawn with a pen that are not brushes, each keeping its own [StrokeInput]. */
@Serializable
enum class StrokeInputTool { LASSO, SELECTION_PEN, FILL, RULER_PEN, BALLOON_PEN, FRAME_PEN, REDRAW, DUST_PEN }

/**
 * CSP's Correction settings for a tool drawn with a pen: Stabilization (FlickerReduction, with
 * FlickerReductionBySpeed), Post correction (BrushRevision with BySpeed, ByViewScale and
 * RevisionBezier) and Sharpen corners (BrushSharpenCorner). Levels run 0..100 as in CSP.
 */
@Serializable
data class StrokeInput(
    val stabilization: Int = 2,
    val stabilizationBySpeed: Boolean = false,
    val postCorrection: Boolean = false,
    val postCorrectionLevel: Int = 10,
    val postCorrectionBySpeed: Boolean = true,
    val postCorrectionByScale: Boolean = true,
    val postCorrectionBezier: Boolean = false,
    val sharpenCorners: Boolean = false,
) {
    fun normalized(): StrokeInput = copy(stabilization = stabilization.coerceIn(0, MAX), postCorrectionLevel = postCorrectionLevel.coerceIn(0, MAX))

    companion object {
        const val MAX = 100

        /** CSP's defaults for each tool: the ruler pen draws unsteadied, the lasso a little steadier. */
        fun defaultFor(tool: StrokeInputTool): StrokeInput = when (tool) {
            StrokeInputTool.RULER_PEN -> StrokeInput(stabilization = 0)
            StrokeInputTool.LASSO -> StrokeInput(stabilization = 6)
            else -> StrokeInput()
        }
    }
}

fun CanvasPreferences.strokeInput(tool: StrokeInputTool): StrokeInput = strokeInputs[tool] ?: StrokeInput.defaultFor(tool)

fun CanvasPreferences.withStrokeInput(tool: StrokeInputTool, input: StrokeInput): CanvasPreferences =
    copy(strokeInputs = strokeInputs + (tool to input.normalized()))
