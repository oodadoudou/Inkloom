package app.inkloom.document

import java.util.UUID
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * CSP's "Erase up to intersection": the eraser removes the stretch of a line between the nearest
 * crossings with other lines on either side of where it touched, or up to the line's ends.
 */
internal object VectorIntersectionErase {
    private class Spot(val x: Float, val y: Float, val pressure: Float, val cut: Boolean)

    /** Pieces shorter than this many pixels, such as a crossing left alone, are dropped. */
    private const val MINIMUM_PIECE_LENGTH = .01f

    private fun length(spots: List<Spot>) = (1 until spots.size).sumOf { hypot(spots[it].x - spots[it - 1].x, spots[it].y - spots[it - 1].y).toDouble() }

    /**
     * The pieces of [stroke] left after erasing; null when the eraser touches no stretch.
     * [touched] says whether a pixel spot with the given line radius is under the eraser.
     */
    fun erase(stroke: VectorStroke, others: List<VectorStroke>, frame: VectorFrame, step: Float,
              touched: (x: Float, y: Float, radius: Float) -> Boolean): List<VectorStroke>? {
        val line = PixelLine(stroke, frame)
        if (line.count == 1) return if (touched(line.x[0], line.y[0], line.width[0] * .5f)) emptyList() else null
        val spots = withCrossings(line, others.map { PixelLine(it, frame) }.filter { overlaps(line, it) })
        // Stretches run between cuts; each is erased whole when any part of it is touched.
        val stretches = mutableListOf<IntRange>()
        var start = 0
        for (i in 1 until spots.size) if (spots[i].cut || i == spots.size - 1) { stretches += start..i; start = i }
        val erased = stretches.map { range -> range.first.until(range.last).any { i -> segmentTouched(spots[i], spots[i + 1], frame, stroke, step, touched) } }
        if (erased.none { it }) return null
        val pieces = mutableListOf<List<Spot>>()
        var current = mutableListOf<Spot>()
        fun close() { if (current.size >= 2 && length(current) > MINIMUM_PIECE_LENGTH) pieces += current; current = mutableListOf() }
        stretches.forEachIndexed { k, range ->
            if (erased[k]) { close(); return@forEachIndexed }
            val from = if (current.isEmpty()) range.first else range.first + 1
            for (i in from..range.last) current += spots[i]
        }
        close()
        return pieces.mapIndexed { index, piece ->
            stroke.copy(id = if (index == 0) stroke.id else UUID.randomUUID().toString(),
                points = piece.flatMap { listOf(frame.pageX(it.x), frame.pageY(it.y), it.pressure) })
        }
    }

    /** The line's points with a cut spot inserted wherever another line crosses it. */
    private fun withCrossings(line: PixelLine, others: List<PixelLine>): List<Spot> {
        val stroke = line.stroke
        val spots = ArrayList<Spot>(line.count + 8)
        for (i in 0 until line.count - 1) {
            spots += Spot(line.x[i], line.y[i], stroke.pressure(i), false)
            val ax = line.x[i]; val ay = line.y[i]; val bx = line.x[i + 1]; val by = line.y[i + 1]
            val crossings = mutableListOf<Float>()
            others.forEach { other ->
                for (j in 0 until other.count - 1) {
                    if (max(other.x[j], other.x[j + 1]) < min(ax, bx) || min(other.x[j], other.x[j + 1]) > max(ax, bx) ||
                        max(other.y[j], other.y[j + 1]) < min(ay, by) || min(other.y[j], other.y[j + 1]) > max(ay, by)) continue
                    VectorEditMath.crossing(ax, ay, bx, by, other.x[j], other.y[j], other.x[j + 1], other.y[j + 1])?.let { crossings += it }
                }
            }
            crossings.sorted().forEach { t ->
                spots += Spot(ax + (bx - ax) * t, ay + (by - ay) * t, stroke.pressure(i) + (stroke.pressure(i + 1) - stroke.pressure(i)) * t, true)
            }
        }
        val last = line.count - 1
        spots += Spot(line.x[last], line.y[last], stroke.pressure(last), false)
        return spots
    }

    private fun segmentTouched(a: Spot, b: Spot, frame: VectorFrame, stroke: VectorStroke, step: Float,
                               touched: (Float, Float, Float) -> Boolean): Boolean {
        val steps = max(1, ceil(hypot(b.x - a.x, b.y - a.y) / step).toInt().coerceAtMost(100_000))
        return (0..steps).any { s ->
            val t = s.toFloat() / steps
            touched(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, frame.radius(stroke, a.pressure + (b.pressure - a.pressure) * t))
        }
    }

    private fun overlaps(a: PixelLine, b: PixelLine): Boolean = b.count >= 2 &&
        a.x.min() <= b.x.max() && a.x.max() >= b.x.min() && a.y.min() <= b.y.max() && a.y.max() >= b.y.min()
}
