package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.BrushOptionGroup
import java.util.Locale

/**
 * The size the brush draws at on the canvas: the same live value the context bar shows. The Studio
 * edits it in place of the preset's own default, so only one size is ever in view.
 */
class BrushStudioSize(val value: Float, val pixels: Boolean, val onValue: (Float) -> Unit) {
    val range: ClosedFloatingPointRange<Float> get() = if (pixels) ContextBarPixelSizes else ContextBarSizes

    /** Rounded to whole pixels on a pixel canvas, as the context bar does. */
    fun normalized(raw: Float): Float {
        val clamped = raw.coerceIn(range.start, range.endInclusive)
        return if (pixels) kotlin.math.round(clamped) else clamped
    }

    fun format(value: Float): String = when {
        pixels -> "${kotlin.math.round(value).toInt()} px"
        value < 10f -> String.format(Locale.ROOT, "%.1f px", value)
        else -> "${value.toInt()} px"
    }
}

/** How the Studio lays out a brush's categories and rows. Pure, so it is tested on the JVM. */
internal object BrushStudioLayout {
    /** The preset's default size; the canvas size ([BrushStudioSize]) stands in for it. */
    const val PRESET_SIZE = "size"

    private val sourceGroups = setOf(
        BrushOptionGroup.TIP, BrushOptionGroup.PAPER, BrushOptionGroup.DUAL_SHAPE,
        BrushOptionGroup.DUAL_GRAIN, BrushOptionGroup.SOURCES,
    )

    /** Whether a category shows source tiles above its rows. */
    fun hasSources(group: BrushOptionGroup): Boolean = group in sourceGroups

    /**
     * Properties first, then the rest in their own order. The preset size is dropped, and a category
     * left with nothing to show goes with it.
     */
    fun panels(
        panels: List<Pair<BrushOptionGroup, List<BrushOptionDescriptor>>>,
    ): List<Pair<BrushOptionGroup, List<BrushOptionDescriptor>>> = panels
        .map { (group, options) -> group to options.filterNot { it.id == PRESET_SIZE } }
        .filter { (group, options) -> options.isNotEmpty() || group == BrushOptionGroup.BASIC || hasSources(group) }
        .sortedBy { (group, _) -> if (group == BrushOptionGroup.BASIC) 0 else 1 }

    /** The category the Studio opens on: the one last used for this brush, else Properties. */
    fun initial(groups: List<BrushOptionGroup>, remembered: BrushOptionGroup?): BrushOptionGroup =
        remembered?.takeIf { it in groups }
            ?: BrushOptionGroup.BASIC.takeIf { it in groups }
            ?: groups.firstOrNull()
            ?: BrushOptionGroup.BASIC

    /** Pressure lists size, then opacity, then the rest, so each switch sits by its curve. */
    fun rows(group: BrushOptionGroup, options: List<BrushOptionDescriptor>): List<BrushOptionDescriptor> =
        if (group != BrushOptionGroup.PRESSURE) options else options.sortedBy {
            when {
                it.id.contains("Size") -> 0
                it.id.contains("Opacity") -> 1
                else -> 2
            }
        }

    /** How a row is drawn. */
    fun kind(option: BrushOptionDescriptor): BrushStudioRowKind = when {
        option.id in choiceIds -> BrushStudioRowKind.CHOICE
        option.id.endsWith("CurveShape") -> BrushStudioRowKind.CURVE
        option.id.endsWith("Enabled") -> BrushStudioRowKind.SWITCH
        else -> BrushStudioRowKind.BAR
    }

    private val choiceIds = setOf("dualComposite", "stampTransfer", "blendMode", "tipOrder", "textureMode", "taperMode", "smoothingSpeedMode", "gapKind", "particleDirection", "colorMixMode", "mixingMode", "paintMixMode", "tipFlipHorizontal", "tipFlipVertical", "thicknessDirection", "colorJitterTarget")

    /** A row's value as printed in its bar: unit ranges as percent, angles in degrees. */
    fun format(option: BrushOptionDescriptor, value: Float): String {
        val range = option.valueRange
        return when {
            option.id.endsWith("rotation", ignoreCase = true) && range.endInclusive > 1f ->
                String.format(Locale.ROOT, "%.0f°", value)
            range.start >= 0f && range.endInclusive <= 1f -> String.format(Locale.ROOT, "%.0f%%", value * 100f)
            range.endInclusive - range.start > 10f -> String.format(Locale.ROOT, "%.0f", value)
            else -> String.format(Locale.ROOT, "%.2f", value)
        }
    }
}

internal enum class BrushStudioRowKind { BAR, SWITCH, CHOICE, CURVE }
