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

    /** Largest change Thicken and Narrow make in one pass, in pixels, at full strength. */
    private const val MAXIMUM_STEP_PIXELS = 10f

    /**
     * CSP's Adjust line width: [process] the widths of [stroke] under [path] (within [radius] pixels,
     * fading to the brush edge), or of the whole line it touches when [wholeLine]. [amount] (0..1) is
     * how much; Fix width sets the width to [fixedWidth] pixels. Returns [stroke] itself when nothing changes.
     */
    fun process(stroke: VectorStroke, frame: VectorFrame, path: VectorGesturePath, radius: Float,
                process: app.inkloom.settings.LineWidthProcess, amount: Float, fixedWidth: Float, wholeLine: Boolean,
                values: WidthValues? = null): VectorStroke {
        if (radius <= 0f || !path.touches(PixelLine(stroke, frame), radius)) return stroke
        val own = PixelLine(stroke, frame)
        val line = if (values != null && !values.addPoints) own else VectorWidths.densified(own, max(1f, radius / 3f))
        val strength = amount.coerceIn(0f, 1f)
        val step = .5f + strength * (MAXIMUM_STEP_PIXELS - .5f)
        val scale = 1f + strength
        var changed = false
        val widths = FloatArray(line.count) { i ->
            val d = path.distance(line.x[i], line.y[i])
            val w = if (wholeLine) 1f else if (d > radius) 0f else 1f - (d / radius).let { it * it }
            if (w <= 0f) line.width[i] else {
                changed = true
                val width = line.width[i]
                if (values != null) when (process) {
                    // CSP's one value per process, applied in full where the brush passes.
                    app.inkloom.settings.LineWidthProcess.THICKEN -> width + values.add * w
                    app.inkloom.settings.LineWidthProcess.NARROW -> (width - values.subtract * w).coerceAtLeast(.1f)
                    app.inkloom.settings.LineWidthProcess.SCALE_UP -> width * values.multiply.pow(w)
                    app.inkloom.settings.LineWidthProcess.SCALE_DOWN -> width * values.divide.pow(w)
                    app.inkloom.settings.LineWidthProcess.FIX -> width + (values.constant - width) * w
                } else when (process) {
                    app.inkloom.settings.LineWidthProcess.THICKEN -> width + step * w
                    app.inkloom.settings.LineWidthProcess.NARROW -> (width - step * w).coerceAtLeast(.1f)
                    app.inkloom.settings.LineWidthProcess.SCALE_UP -> width * scale.pow(w)
                    app.inkloom.settings.LineWidthProcess.SCALE_DOWN -> width / scale.pow(w)
                    app.inkloom.settings.LineWidthProcess.FIX -> width + (fixedWidth - width) * w
                }
            }
        }
        return if (changed) VectorWidths.withWidths(line, widths) else stroke
    }

    /** Adjust line width's values in pixels (add, subtract, constant) and factors (multiply, divide), and Add points. */
    data class WidthValues(val add: Float, val subtract: Float, val multiply: Float, val divide: Float, val constant: Float, val addPoints: Boolean)
}
