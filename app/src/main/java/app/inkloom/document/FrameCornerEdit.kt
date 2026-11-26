package app.inkloom.document

import kotlin.math.hypot

/** A frame corner [index], or with [edge] the edge from that corner to the next, under the pointer. */
data class FrameHandle(val frameId: String, val index: Int, val edge: Boolean)

/**
 * Frame editing as CSP's Object tool does it: corners and edges are dragged, and the frames next to
 * them, across a gutter, follow so the gutters keep their width. Frames are page fractions; the
 * move is in page fractions; distances are page units.
 */
object FrameCornerEdit {
    /** Corners within [cornerReach] win over edges within [edgeReach]; the topmost frame first. */
    fun handleAt(frames: List<ComicFrame>, x: Float, y: Float, cornerReach: Float, edgeReach: Float,
                 pageWidth: Float, pageHeight: Float): FrameHandle? {
        val p = x * pageWidth to y * pageHeight
        var best: FrameHandle? = null; var bestDistance = cornerReach
        frames.asReversed().forEach { frame ->
            FrameShapes.corners(frame, pageWidth, pageHeight).forEachIndexed { i, c ->
                val d = hypot(c.first - p.first, c.second - p.second)
                if (d <= bestDistance) { bestDistance = d; best = FrameHandle(frame.id, i, edge = false) }
            }
        }
        if (best != null) return best
        bestDistance = edgeReach
        frames.asReversed().forEach { frame ->
            val c = FrameShapes.corners(frame, pageWidth, pageHeight)
            c.indices.forEach { i ->
                val d = FrameShapes.distanceToSegment(p, c[i], c[(i + 1) % c.size])
                if (d <= bestDistance) { bestDistance = d; best = FrameHandle(frame.id, i, edge = true) }
            }
        }
        return best
    }

    /**
     * [frames] with the handle moved by ([dx], [dy]). Corners of other frames within [follow] page
     * units of a moved corner, or lying across the gutter from a moved edge, move with it.
     */
    fun moved(frames: List<ComicFrame>, handle: FrameHandle, dx: Float, dy: Float, follow: Float,
              pageWidth: Float, pageHeight: Float): List<ComicFrame> {
        val frame = frames.firstOrNull { it.id == handle.frameId } ?: return frames
        val corners = FrameShapes.corners(frame, pageWidth, pageHeight)
        if (handle.index !in corners.indices) return frames
        val a = corners[handle.index]; val b = corners[(handle.index + 1) % corners.size]
        val movedOwn = if (handle.edge) setOf(handle.index, (handle.index + 1) % corners.size) else setOf(handle.index)
        fun follows(c: Pair<Float, Float>): Boolean =
            if (handle.edge) acrossEdge(c, a, b, follow) else hypot(c.first - a.first, c.second - a.second) <= follow
        return frames.map { other ->
            val moves = if (other.id == frame.id) movedOwn else
                FrameShapes.corners(other, pageWidth, pageHeight).withIndex().filter { follows(it.value) }.mapTo(hashSetOf()) { it.index }
            if (moves.isEmpty()) other
            else other.copy(points = other.points.mapIndexed { i, v -> if (i / 2 in moves) v + if (i % 2 == 0) dx else dy else v })
        }
    }

    /** True when [c] faces the edge [a]–[b] across at most [follow] page units, between the edge's ends. */
    private fun acrossEdge(c: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>, follow: Float): Boolean {
        val dx = b.first - a.first; val dy = b.second - a.second
        val length = hypot(dx, dy)
        if (length < 1e-3f) return false
        val along = ((c.first - a.first) * dx + (c.second - a.second) * dy) / (length * length)
        val across = kotlin.math.abs((c.first - a.first) * dy - (c.second - a.second) * dx) / length
        return along in -EDGE_SLACK..1f + EDGE_SLACK && across <= follow
    }

    private const val EDGE_SLACK = 1e-3f
}
