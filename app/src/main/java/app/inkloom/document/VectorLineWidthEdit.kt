package app.inkloom.document

import kotlin.math.max
import kotlin.math.pow

/** Correct line edits that change vector line widths under a brush. */
object VectorLineWidthEdit {
    /** Largest width factor [adjust] applies at full strength. */
    private const val MAXIMUM_FACTOR = 3f

    /** Width factor for a correction strength: 0 thins to a third, ½ keeps, 1 thickens threefold. */
    fun factor(amount: Float): Float = MAXIMUM_FACTOR.pow((amount.coerceIn(0f, 1f) - .5f) * 2f)

    /**
     * Scales the widths of [stroke] within [radius] pixels of [path] by [factor], fading out
     * towards the brush edge. Returns [stroke] itself when nothing changes.
     */
    fun adjust(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, radius: Float, factor: Float): VectorStroke {
        if (factor == 1f || radius <= 0f || !path.touches(PixelLine(stroke, frame), radius)) return stroke
        val line = VectorWidths.densified(PixelLine(stroke, frame), max(1f, radius / 3f))
        var changed = false
        val widths = FloatArray(line.count) { i ->
            val d = path.distance(line.x[i], line.y[i])
            if (d > radius) line.width[i] else {
                changed = true
                val falloff = 1f - (d / radius).let { it * it }
                line.width[i] * factor.pow(falloff)
            }
        }
        return if (changed) VectorWidths.withWidths(line, widths) else stroke
    }

    /**
     * Sets the widths of [stroke] within [radius] pixels of [path] to the pen's width at the
     * path's pressure there: [penDiameter] pixels at full pressure, [penMinimumScale] of it at none.
     */
    fun redraw(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, radius: Float, penDiameter: Float, penMinimumScale: Float): VectorStroke {
        if (radius <= 0f || !path.touches(PixelLine(stroke, frame), radius)) return stroke
        val line = VectorWidths.densified(PixelLine(stroke, frame), max(1f, radius / 3f))
        var changed = false
        val widths = FloatArray(line.count) { i ->
            val (d, pressure) = path.nearest(line.x[i], line.y[i])
            if (d > radius) line.width[i] else {
                changed = true
                penDiameter * (penMinimumScale + (1f - penMinimumScale) * pressure.coerceIn(0f, 1f))
            }
        }
        return if (changed) VectorWidths.withWidths(line, widths) else stroke
    }
}
