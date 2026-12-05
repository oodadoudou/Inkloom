package app.inkloom.document

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot

/**
 * CSP's Magnetic lasso: the lasso snaps to the nearest line art within its reach. [ink] is the line
 * strength of a [width] × [height] map of the page (0..255, row by row); [paths] are vector centre
 * lines in page fractions (x, y, …), which win over pixels when Snap to vector paths is on.
 */
class LineArtMagnet(
    private val width: Int,
    private val height: Int,
    private val ink: ByteArray,
    private val paths: List<FloatArray> = emptyList(),
    private val threshold: Int = INK_THRESHOLD,
) {
    init { require(width > 0 && height > 0 && ink.size == width * height) }

    /** Page fractions ([x], [y]) moved onto the nearest line within [reach] (a fraction of the page width), or kept. */
    fun snap(x: Float, y: Float, reach: Float): Pair<Float, Float> {
        if (reach <= 0f) return x to y
        nearestPath(x, y, reach)?.let { return it }
        return nearestInk(x, y, reach) ?: (x to y)
    }

    private fun nearestInk(x: Float, y: Float, reach: Float): Pair<Float, Float>? {
        val px = x * width; val py = y * height
        val r = reach * width
        var best = Float.MAX_VALUE; var bx = -1; var by = -1
        for (j in floor(py - r).toInt().coerceAtLeast(0)..ceil(py + r).toInt().coerceAtMost(height - 1)) {
            for (i in floor(px - r).toInt().coerceAtLeast(0)..ceil(px + r).toInt().coerceAtMost(width - 1)) {
                if ((ink[j * width + i].toInt() and 0xff) < threshold) continue
                val d = hypot(i + .5f - px, j + .5f - py)
                if (d <= r && d < best) { best = d; bx = i; by = j }
            }
        }
        return if (bx < 0) null else (bx + .5f) / width to (by + .5f) / height
    }

    private fun nearestPath(x: Float, y: Float, reach: Float): Pair<Float, Float>? {
        if (paths.isEmpty()) return null
        // Distances in page-width units, so a path snaps as far as pixels do.
        val aspect = height.toFloat() / width
        var best = reach; var hit: Pair<Float, Float>? = null
        paths.forEach { path ->
            for (k in 0 until path.size / 2 - 1) {
                val ax = path[k * 2]; val ay = path[k * 2 + 1] * aspect
                val bx = path[k * 2 + 2]; val by = path[k * 2 + 3] * aspect
                val qx = x; val qy = y * aspect
                val dx = bx - ax; val dy = by - ay
                val len = dx * dx + dy * dy
                val t = if (len <= 0f) 0f else (((qx - ax) * dx + (qy - ay) * dy) / len).coerceIn(0f, 1f)
                val cx = ax + dx * t; val cy = ay + dy * t
                val d = hypot(qx - cx, qy - cy)
                if (d <= best) { best = d; hit = cx to cy / aspect }
            }
        }
        return hit
    }

    companion object {
        /** Half strength: anti-aliased line edges count as line from their middle. */
        const val INK_THRESHOLD = 128
    }
}
