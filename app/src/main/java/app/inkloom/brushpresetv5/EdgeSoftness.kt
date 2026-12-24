package app.inkloom.brushpresetv5

import kotlin.math.abs

/**
 * Five steps of how soft a round tip's outline is, softest first, for the row of tip buttons. Each
 * step is a hardness and flow pair, matched against sample strokes 50 px wide: the edge (rising from
 * 10% to 90% of the stroke's peak, over its width at half the peak) is about .36, .17, .10, .06 and
 * .03, and the softer steps lay fainter paint, peaking at about 86%, 92%, 96% and 99% of the hardest.
 */
object EdgeSoftness {
    data class Step(val hardness: Float, val flow: Float)

    val steps = listOf(Step(.25f, .25f), Step(.8f, .25f), Step(.85f, .35f), Step(.85f, .55f), Step(.9f, 1f))

    /** The steps of a brush that smudges or blurs: how far its full-strength middle reaches; it has no flow. */
    private val blendSteps = listOf(0f, .3f, .55f, .8f, 1f)

    /** The steps [preset] chooses from; a blend brush keeps the flow it has. */
    fun stepsFor(preset: BrushPresetV5): List<Step> =
        if (preset.blend == null) steps else blendSteps.map { Step(it, preset.deposition.flow) }

    /** The step a brush is on, or null when its hardness and flow are its own. */
    fun stepOf(preset: BrushPresetV5): Int? = stepsFor(preset).indexOfFirst {
        abs(it.hardness - preset.tip.hardness) < TOLERANCE && abs(it.flow - preset.deposition.flow) < TOLERANCE
    }.takeIf { it >= 0 }

    /** [preset] on [step]: its hardness and flow set, nothing else changed. */
    fun apply(preset: BrushPresetV5, step: Int): BrushPresetV5 {
        val chosen = stepsFor(preset)[step.coerceIn(steps.indices)]
        return preset.copy(tip = preset.tip.copy(hardness = chosen.hardness), deposition = preset.deposition.copy(flow = chosen.flow))
    }

    private const val TOLERANCE = .005f
}
