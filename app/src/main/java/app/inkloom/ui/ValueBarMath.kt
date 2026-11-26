package app.inkloom.ui

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor

/** The arithmetic of a value bar, apart from Compose so it can be tested. */
internal object ValueBarMath {
    private const val GRID_EPSILON = 1e-4f

    /**
     * The value after a horizontal drag of [dx] px across a bar [width] px wide, the finger [away] px
     * above or below the bar. The whole range spans the bar; moving away from it makes each pixel count
     * for less (half at 48 dp away, a quarter at 144 dp), for fine adjustment, as Procreate's sliders do.
     */
    fun dragged(value: Float, range: ClosedFloatingPointRange<Float>, dx: Float, width: Float, away: Float, fineUnit: Float): Float {
        if (width <= 0f) return value
        val sensitivity = 1f / (1f + (abs(away) / fineUnit.coerceAtLeast(1f)))
        return (value + dx / width * (range.endInclusive - range.start) * sensitivity).coerceIn(range.start, range.endInclusive)
    }

    /** The bar position (0..1) after a drag, by the same rule as [dragged] over a 0..1 range. */
    fun draggedFraction(fraction: Float, dx: Float, width: Float, away: Float, fineUnit: Float): Float =
        dragged(fraction, 0f..1f, dx, width, away, fineUnit)

    /** Bar position of [value] on a square-root curve, finer at the small end (brush sizes). */
    fun sqrtFraction(value: Float, range: ClosedFloatingPointRange<Float>): Float = kotlin.math.sqrt(fraction(value, range))

    /** The value at bar position [fraction] on a square-root curve. */
    fun sqrtValue(fraction: Float, range: ClosedFloatingPointRange<Float>): Float =
        range.start + fraction.coerceIn(0f, 1f).let { it * it } * (range.endInclusive - range.start)

    /** The filled fraction of the bar for [value]. */
    fun fraction(value: Float, range: ClosedFloatingPointRange<Float>): Float =
        if (range.endInclusive <= range.start) 0f else ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)

    /** A typed entry as a value in range, or null when it isn't a number. */
    fun parsed(text: String, range: ClosedFloatingPointRange<Float>): Float? =
        number(text)?.coerceIn(range.start, range.endInclusive)

    /**
     * A typed entry for a bar whose shown value is [percentOfUnit] (a 0..1 value printed as a percent):
     * "50" then means half. Otherwise the same as [parsed].
     */
    fun typed(text: String, range: ClosedFloatingPointRange<Float>, percentOfUnit: Boolean): Float? =
        if (percentOfUnit) number(text)?.div(100f)?.coerceIn(range.start, range.endInclusive) else parsed(text, range)

    /** Whether [shown] prints a small-range value as a percent, so typing should be read as one. */
    fun percentOfUnit(shown: String, range: ClosedFloatingPointRange<Float>): Boolean =
        shown.trim().endsWith("%") && range.endInclusive <= 10f

    /** The text a typing box starts with: the shown value's number, without its unit. */
    fun editable(shown: String): String = shown.filter { it.isDigit() || it == '.' || it == '-' }

    /**
     * One step of [step] up ([by] > 0) or down: to the next grid point of [step] counted from the
     * range start, so a value between grid points lands on one instead of drifting. Clamped to [range].
     */
    fun stepped(value: Float, range: ClosedFloatingPointRange<Float>, step: Float, by: Int): Float {
        if (!(step > 0f) || by == 0 || !value.isFinite()) return value.coerceIn(range.start, range.endInclusive)
        val index = (value - range.start) / step
        val target = if (by > 0) floor(index + GRID_EPSILON) + by else ceil(index - GRID_EPSILON) + by
        return (range.start + target * step).coerceIn(range.start, range.endInclusive)
    }

    /** A step of one shown unit: .01 (one percent) on a range up to 10 wide, else 1. */
    fun defaultStep(range: ClosedFloatingPointRange<Float>): Float =
        if (range.endInclusive - range.start <= 10f) .01f else 1f

    private fun number(text: String): Float? =
        text.trim().removeSuffix("%").removeSuffix("px").removeSuffix("°").trim().replace(',', '.').toFloatOrNull()?.takeIf { it.isFinite() }
}
