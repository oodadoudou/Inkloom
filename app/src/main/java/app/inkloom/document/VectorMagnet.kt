package app.inkloom.document

import kotlin.math.hypot
import kotlin.math.min

/**
 * CSP's vector magnet: the ends of a new vector line are pulled onto nearby lines (their ends
 * first, then anywhere along them) so outlines close cleanly for fills. With [wholeLine] the
 * line is also pulled onto lines it runs along. All distances are frame pixels.
 */
object VectorMagnet {
    private const val MINIMUM_REACH_DP = 6f
    private const val MAXIMUM_REACH_DP = 40f
    /** An end snap bends the line back over this many reaches, so it eases into the new end. */
    private const val BLEND_REACHES = 3f
    /** A line this many reaches long may close onto its own start. */
    private const val SELF_CLOSE_REACHES = 4f

    /** Snap reach in dp on screen for a strength from 0 to 1. */
    fun reachDp(strength: Float) = MINIMUM_REACH_DP + strength.coerceIn(0f, 1f) * (MAXIMUM_REACH_DP - MINIMUM_REACH_DP)

    /**
     * Where an end at (px, py) snaps: the nearest line end within [reach], else the nearest spot
     * on a line's centre within [reach]; null when no line is that close.
     */
    internal fun target(lines: List<PixelLine>, px: Float, py: Float, reach: Float): Pair<Float, Float>? {
        val near = lines.filter { it.boundsNear(px, py, reach) }
        var end: Pair<Float, Float>? = null; var endDistance = reach
        near.forEach { line ->
            for (i in intArrayOf(0, line.count - 1)) {
                val d = hypot(line.x[i] - px, line.y[i] - py)
                if (d <= endDistance) { endDistance = d; end = line.x[i] to line.y[i] }
            }
        }
        end?.let { return it }
        return near.map { it.nearestSpot(px, py) }.filter { it.distance <= reach }.minByOrNull { it.distance }?.let { it.x to it.y }
    }

    /** [stroke] with its ends (and, with [wholeLine], its body) pulled onto the lines of [content]; [stroke] itself when nothing moves. */
    fun snap(stroke: VectorStroke, content: VectorLayerContent, frame: VectorFrame, reach: Float, wholeLine: Boolean): VectorStroke {
        if (reach <= 0f) return stroke
        val line = PixelLine(stroke, frame)
        val others = content.strokes.filter { it.id != stroke.id }.map { PixelLine(it, frame) }
        val dx = FloatArray(line.count); val dy = FloatArray(line.count)
        if (wholeLine) pullBody(line, others, reach, dx, dy)
        val last = line.count - 1
        val start = target(others, line.x[0], line.y[0], reach)
        start?.let { (tx, ty) -> blendEnd(line, fromStart = true, tx - line.x[0] - dx[0], ty - line.y[0] - dy[0], reach, dx, dy) }
        if (last > 0) {
            val end = target(others, line.x[last], line.y[last], reach) ?: selfClose(line, start, reach)
            end?.let { (tx, ty) -> blendEnd(line, fromStart = false, tx - line.x[last] - dx[last], ty - line.y[last] - dy[last], reach, dx, dy) }
        }
        if ((0 until line.count).all { dx[it] == 0f && dy[it] == 0f }) return stroke
        val points = ArrayList<Float>(stroke.points.size)
        for (i in 0 until line.count) {
            val moved = dx[i] != 0f || dy[i] != 0f
            points += if (moved) frame.pageX(line.x[i] + dx[i]) else stroke.x(i)
            points += if (moved) frame.pageY(line.y[i] + dy[i]) else stroke.y(i)
            points += stroke.pressure(i)
        }
        return stroke.copy(points = points)
    }

    /** A long line whose end comes back near its own start closes onto it. */
    private fun selfClose(line: PixelLine, start: Pair<Float, Float>?, reach: Float): Pair<Float, Float>? {
        if (line.length < SELF_CLOSE_REACHES * reach) return null
        val (sx, sy) = start ?: (line.x[0] to line.y[0])
        val last = line.count - 1
        return (sx to sy).takeIf { hypot(line.x[last] - sx, line.y[last] - sy) <= reach }
    }

    /** Adds an end offset that fades out along the line, so the end lands exactly and the rest eases in. */
    private fun blendEnd(line: PixelLine, fromStart: Boolean, ox: Float, oy: Float, reach: Float, dx: FloatArray, dy: FloatArray) {
        if (ox == 0f && oy == 0f) return
        val total = line.length
        val blend = if (line.count < 2) 1f else min(BLEND_REACHES * reach, total * .5f).coerceAtLeast(1e-3f)
        for (i in 0 until line.count) {
            val along = if (fromStart) line.arc[i] else total - line.arc[i]
            val u = 1f - along / blend
            if (u <= 0f) continue
            val w = if (along <= 0f) 1f else u * u * (3f - 2f * u)
            dx[i] += ox * w; dy[i] += oy * w
        }
    }

    /** Pulls each point onto the nearest line within [reach]: fully within half the reach, fading out beyond. */
    private fun pullBody(line: PixelLine, others: List<PixelLine>, reach: Float, dx: FloatArray, dy: FloatArray) {
        for (i in 0 until line.count) {
            val spot = others.filter { it.boundsNear(line.x[i], line.y[i], reach) }
                .map { it.nearestSpot(line.x[i], line.y[i]) }.minByOrNull { it.distance } ?: continue
            if (spot.distance > reach || spot.distance == 0f) continue
            val w = if (spot.distance <= reach * .5f) 1f else (reach - spot.distance) / (reach * .5f)
            dx[i] = (spot.x - line.x[i]) * w; dy[i] = (spot.y - line.y[i]) * w
        }
    }
}
