package app.inkloom.engine.v5.runtime

import app.inkloom.engine.v5.input.InputTool
import kotlin.math.ceil
import kotlin.math.hypot

/** Pen samples along a figure outline, so the figure paints as one stroke of the current brush. */
object FigureSamples {
    /** Longest stroke a figure feeds the painter; longer outlines space their samples further apart. */
    const val MAX_SAMPLES = 4096
    private const val STEP_NANOS = 1_000_000L

    /**
     * Samples every pixel or so along [outline] (x, y pairs), with every corner kept. Full pressure and
     * no tilt, so the stroke has the brush's constant width; times start at [startNanos].
     */
    fun along(outline: FloatArray, startNanos: Long): List<RawDocumentSample> {
        if (outline.size < 2) return emptyList()
        var total = 0f
        for (i in 1 until outline.size / 2) total += hypot(outline[i * 2] - outline[i * 2 - 2], outline[i * 2 + 1] - outline[i * 2 - 1])
        val spacing = maxOf(1f, total / MAX_SAMPLES)
        val points = ArrayList<Pair<Float, Float>>()
        points += outline[0] to outline[1]
        for (i in 1 until outline.size / 2) {
            val ax = outline[i * 2 - 2]; val ay = outline[i * 2 - 1]; val bx = outline[i * 2]; val by = outline[i * 2 + 1]
            val length = hypot(bx - ax, by - ay)
            if (length < 1e-4f) continue
            val steps = ceil(length / spacing).toInt()
            for (k in 1..steps) points += ax + (bx - ax) * k / steps to ay + (by - ay) * k / steps
        }
        return points.mapIndexed { index, (x, y) ->
            val time = startNanos + index * STEP_NANOS
            RawDocumentSample(x, y, time, time, 1f, 0f, 0f, InputTool.STYLUS)
        }
    }
}
