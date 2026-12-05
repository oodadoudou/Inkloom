package app.inkloom.document

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

/**
 * Fill and automatic selection referring to vector centre lines (CSP's "Vector center line"):
 * vector lines take part as one-pixel centre lines rather than their drawn width, so flat colour
 * reaches the middle of the ink with no halo. A line end that visibly touches another line, or
 * comes within [closeGap] pixels of it, is bridged to that line's centre, so drawn outlines stay
 * closed. Lines are traced edge-connected, so no fill leaks through them diagonally.
 */
object VectorCenterLines {
    /** A frame-sized mask (row-major) with every line's centre and the closing bridges set. */
    fun mask(contents: List<VectorLayerContent>, frame: VectorFrame, closeGap: Float): BooleanArray =
        Segments(contents, frame, closeGap).mask(0, 0, frame.width, frame.height)

    /** Every centre-line segment and bridge, worked out once and plotted into any part of the frame. */
    class Segments(contents: List<VectorLayerContent>, frame: VectorFrame, closeGap: Float) {
        private val segments: List<FloatArray> = run {
            val lines = contents.flatMap { it.strokes }.map { PixelLine(it, frame) }
            lines.flatMap { line ->
                if (line.count == 1) listOf(floatArrayOf(line.x[0], line.y[0], line.x[0], line.y[0]))
                else (0 until line.count - 1).map { i -> floatArrayOf(line.x[i], line.y[i], line.x[i + 1], line.y[i + 1]) }
            } + bridges(lines, closeGap)
        }

        /** The [width] × [height] part of the mask whose top-left corner is ([left], [top]) of the frame. */
        fun mask(left: Int, top: Int, width: Int, height: Int): BooleanArray {
            val mask = BooleanArray(width * height)
            segments.forEach { plot(mask, width, height, it[0] - left, it[1] - top, it[2] - left, it[3] - top) }
            return mask
        }
    }

    /**
     * Segments (x0, y0, x1, y1) from each line end to the nearest centre that its drawn width
     * reaches, widths of both lines plus [closeGap] apart at most. A line's own body counts,
     * away from the end itself, so a loop drawn as one line closes too.
     */
    internal fun bridges(lines: List<PixelLine>, closeGap: Float): List<FloatArray> = lines.flatMapIndexed { index, line ->
        if (line.count < 2) return@flatMapIndexed emptyList()
        listOf(0, line.count - 1).mapNotNull { end ->
            val ex = line.x[end]; val ey = line.y[end]
            val radius = line.width[end] * .5f
            val skip = 2f * (radius + closeGap) + 2f
            val own = if (end == 0) line.nearestSpotOutside(ex, ey, -1f, skip) else line.nearestSpotOutside(ex, ey, line.length - skip, line.length + 1f)
            val spots = lines.filterIndexed { other, _ -> other != index }
                .filter { it.boundsNear(ex, ey, radius + it.width.max() * .5f + closeGap) }
                .map { it.nearestSpot(ex, ey) } + listOfNotNull(own)
            spots.filter { it.distance > .5f && it.distance <= radius + it.radius + closeGap }
                .minByOrNull { it.distance }?.let { floatArrayOf(ex, ey, it.x, it.y) }
        }
    }

    /** Sets the pixels the segment passes through, stepping only to edge neighbours. */
    internal fun plot(mask: BooleanArray, width: Int, height: Int, x0: Float, y0: Float, x1: Float, y1: Float) {
        var ix = floor(x0).toInt(); var iy = floor(y0).toInt()
        val ex = floor(x1).toInt(); val ey = floor(y1).toInt()
        val dx = x1 - x0; val dy = y1 - y0
        val stepX = if (dx > 0) 1 else -1; val stepY = if (dy > 0) 1 else -1
        var nextX = if (dx == 0f) Float.MAX_VALUE else ((if (stepX > 0) ix + 1 else ix) - x0) / dx
        var nextY = if (dy == 0f) Float.MAX_VALUE else ((if (stepY > 0) iy + 1 else iy) - y0) / dy
        val deltaX = if (dx == 0f) Float.MAX_VALUE else abs(1f / dx)
        val deltaY = if (dy == 0f) Float.MAX_VALUE else abs(1f / dy)
        fun set() { if (ix in 0 until width && iy in 0 until height) mask[iy * width + ix] = true }
        set()
        repeat(max(0, abs(ex - ix) + abs(ey - iy)).coerceAtMost(MAXIMUM_STEPS)) {
            if (nextX < nextY) { ix += stepX; nextX += deltaX } else { iy += stepY; nextY += deltaY }
            set()
        }
    }

    private const val MAXIMUM_STEPS = 1_000_000
}
