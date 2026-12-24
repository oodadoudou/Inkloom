package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.engine.v5.coordinates.DocumentRect
import app.inkloom.engine.v5.input.InputSample
import app.inkloom.engine.v5.input.InputSampleBatch
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Joins the pen reports of [path] by a smooth curve instead of straight lines, so a quick arc, whose
 * reports lie far apart, has no corners. The curve is a centripetal Catmull-Rom spline (Yuksel, Schaefer
 * and Keyser 2011): it passes through every report and never loops or forms a cusp between two.
 *
 * A stretch bends by the report after it, so a long one waits for that; short ones, where a straight
 * line shows no corner, are passed on at once. Nothing passed on is ever changed.
 */
class CurvedStrokeSession(private val path: StrokeSession, private val maximumRadius: Float) : StrokeSession {
    override val transactionId: Long get() = path.transactionId

    /** How far, in document pixels, a straight piece may leave the curve: unseen, and more under a big tip, whose every piece costs more. */
    private val flatness = maxOf(FINEST_FLATNESS, maximumRadius / 5_000f)

    /** The last report passed on, and the last one before it at another place. */
    private var drawn: StrokeSample? = null
    private var before: StrokeSample? = null
    /** A report whose stretch waits for the next one. */
    private var held: StrokeSample? = null

    override fun begin(sample: InputSample): PaintBatch = curved(path.begin(sample))
    override fun append(samples: InputSampleBatch): PaintBatch = curved(path.append(samples))
    override fun finish(sample: InputSample?): PaintBatch = curved(path.finish(sample))
    override fun cancel() = path.cancel()

    private fun curved(batch: PaintBatch): PaintBatch {
        val output = ArrayList<StrokeSample>(batch.samples.size)
        batch.samples.forEach { accept(it, output) }
        if (batch.terminal) release(null, output)
        val bounds = output.takeIf { it.isNotEmpty() }?.let { values ->
            DocumentRect(values.minOf { it.point.x }, values.minOf { it.point.y },
                values.maxOf { it.point.x }, values.maxOf { it.point.y }).outset(maximumRadius)
        }
        return batch.copy(samples = output, dirtyBounds = bounds)
    }

    private fun accept(sample: StrokeSample, output: MutableList<StrokeSample>) {
        release(sample, output)
        val from = drawn
        val length = from?.let { distance(it.point, sample.point) } ?: 0f
        if (length > LONGEST_STRAIGHT) { held = sample; return }
        output += sample
        if (length > SAME_PLACE) before = from
        drawn = sample
    }

    /** Passes on the waiting stretch, now that [next], the report after it, is known. */
    private fun release(next: StrokeSample?, output: MutableList<StrokeSample>) {
        val end = held ?: return
        val start = requireNotNull(drawn)
        join(before, start, end, next, output)
        held = null
        before = start
        drawn = end
    }

    private fun join(before: StrokeSample?, start: StrokeSample, end: StrokeSample, after: StrokeSample?, output: MutableList<StrokeSample>) {
        val chordX = end.point.x - start.point.x
        val chordY = end.point.y - start.point.y
        val span = sqrt(hypot(chordX, chordY))
        val startSpan = before?.let { sqrt(distance(it.point, start.point)) } ?: 0f
        val endSpan = after?.takeIf { distance(end.point, it.point) > SAME_PLACE }?.let { sqrt(distance(end.point, it.point)) } ?: 0f
        // The curve's direction at a report, from the reports on both sides of it, for this stretch run through in 0..1.
        fun tangent(chord: Float, side: Float, sideSpan: Float): Float =
            chord + span * (side / sideSpan - (side + chord) / (sideSpan + span))
        var startX = 0f; var startY = 0f; var endX = 0f; var endY = 0f
        if (startSpan > 0f) {
            startX = tangent(chordX, start.point.x - requireNotNull(before).point.x, startSpan)
            startY = tangent(chordY, start.point.y - before.point.y, startSpan)
        }
        if (endSpan > 0f) {
            endX = tangent(chordX, requireNotNull(after).point.x - end.point.x, endSpan)
            endY = tangent(chordY, after.point.y - end.point.y, endSpan)
        }
        // Where the line begins or ends it bends evenly, as a parabola.
        if (startSpan <= 0f) {
            startX = if (endSpan > 0f) 2f * chordX - endX else chordX
            startY = if (endSpan > 0f) 2f * chordY - endY else chordY
        }
        if (endSpan <= 0f) { endX = 2f * chordX - startX; endY = 2f * chordY - startY }
        // As many straight pieces as keep within [flatness] of the curve, by its strongest bend.
        val bend = maxOf(hypot(6f * chordX - 4f * startX - 2f * endX, 6f * chordY - 4f * startY - 2f * endY),
            hypot(6f * chordX - 2f * startX - 4f * endX, 6f * chordY - 2f * startY - 4f * endY))
        val pieces = ceil(sqrt(bend / (8f * flatness))).toInt().coerceIn(1, MOST_PIECES)
        for (piece in 1 until pieces) {
            val t = piece.toFloat() / pieces
            val rest = 1f - t
            // Hermite form, from the start: chord and the two directions.
            val along = t * t * (3f - 2f * t)
            val fromStart = t * rest * rest
            val fromEnd = -t * t * rest
            output += start.towards(end, t).copy(point = DocumentPoint(
                start.point.x + chordX * along + startX * fromStart + endX * fromEnd,
                start.point.y + chordY * along + startY * fromStart + endY * fromEnd))
        }
        output += end
    }

    private fun distance(a: DocumentPoint, b: DocumentPoint): Float = hypot(b.x - a.x, b.y - a.y)

    private companion object {
        /** Document pixels: up to this far apart, reports are joined by a straight line at once. */
        const val LONGEST_STRAIGHT = 3f
        const val SAME_PLACE = 1e-3f
        const val FINEST_FLATNESS = .03f
        const val MOST_PIECES = 256
    }
}
