package app.inkloom.document

import kotlin.math.hypot

/**
 * CSP's Keep gutters aligned: nothing else moves ([NONE]); frames across the gutter from the dragged
 * side or at the dragged corner follow ([HORIZONTAL_ADJACENT]); or every frame with a side on the
 * dragged gutter line follows, so the whole gutter shifts ([ALL]).
 */
enum class FrameGutterKeep { NONE, HORIZONTAL_ADJACENT, ALL }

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
              pageWidth: Float, pageHeight: Float, keep: FrameGutterKeep = FrameGutterKeep.HORIZONTAL_ADJACENT): List<ComicFrame> {
        val frame = frames.firstOrNull { it.id == handle.frameId } ?: return frames
        val corners = FrameShapes.corners(frame, pageWidth, pageHeight)
        if (handle.index !in corners.indices) return frames
        val a = corners[handle.index]; val b = corners[(handle.index + 1) % corners.size]
        val movedOwn = if (handle.edge) setOf(handle.index, (handle.index + 1) % corners.size) else setOf(handle.index)
        fun follows(c: Pair<Float, Float>): Boolean = when {
            keep == FrameGutterKeep.ALL && handle.edge -> nearLine(c, a, b, follow)
            handle.edge -> acrossEdge(c, a, b, follow)
            else -> hypot(c.first - a.first, c.second - a.second) <= follow
        }
        return frames.map { other ->
            val moves = if (other.id == frame.id) movedOwn else if (keep == FrameGutterKeep.NONE) emptySet() else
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

    /** True when [c] lies within [follow] page units of the whole line through [a] and [b]. */
    private fun nearLine(c: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>, follow: Float): Boolean {
        val dx = b.first - a.first; val dy = b.second - a.second
        val length = hypot(dx, dy)
        if (length < 1e-3f) return false
        return kotlin.math.abs((c.first - a.first) * dy - (c.second - a.second) * dx) / length <= follow
    }

    /**
     * CSP's triangle on a frame side: [frames] with side [index] of frame [frameId] (from that corner
     * to the next) moved straight out to the page edge it faces. Unchanged when it is there already.
     */
    fun extendedToEdge(frames: List<ComicFrame>, frameId: String, index: Int, pageWidth: Float, pageHeight: Float): List<ComicFrame> {
        val frame = frames.firstOrNull { it.id == frameId } ?: return frames
        val side = outwardSide(frame, index, pageWidth, pageHeight) ?: return frames
        val ends = setOf(index, (index + 1) % frame.count)
        // CSP's second use of the triangle: a frame across the gutter on that side is met, removing the gutter;
        // with none, the side goes to the page edge.
        val target = neighbourEdge(frames, frame, index, side) ?: when (side) { PageSide.LEFT, PageSide.TOP -> 0f; PageSide.RIGHT, PageSide.BOTTOM -> 1f }
        val extended = frame.copy(points = frame.points.mapIndexed { i, v ->
            if (i / 2 !in ends) v else when (side) {
                PageSide.LEFT, PageSide.RIGHT -> if (i % 2 == 0) target else v
                PageSide.TOP, PageSide.BOTTOM -> if (i % 2 == 1) target else v
            }
        })
        return frames.map { if (it.id == frameId) extended else it }
    }

    /**
     * The facing edge of the nearest other frame beyond side [index] of [frame] towards [side] (overlapping it
     * along the side), as a page fraction; null when no frame lies that way or it already touches.
     */
    private fun neighbourEdge(frames: List<ComicFrame>, frame: ComicFrame, index: Int, side: PageSide): Float? {
        val next = (index + 1) % frame.count
        val horizontal = side == PageSide.LEFT || side == PageSide.RIGHT
        fun along(f: ComicFrame) = (0 until f.count).map { if (horizontal) f.y(it) else f.x(it) }.let { it.min()..it.max() }
        fun across(f: ComicFrame) = (0 until f.count).map { if (horizontal) f.x(it) else f.y(it) }
        val position = if (horizontal) (frame.x(index) + frame.x(next)) / 2f else (frame.y(index) + frame.y(next)) / 2f
        val span = (if (horizontal) frame.y(index) to frame.y(next) else frame.x(index) to frame.x(next)).let { (a, b) -> minOf(a, b)..maxOf(a, b) }
        val forward = side == PageSide.RIGHT || side == PageSide.BOTTOM
        return frames.filter { it.id != frame.id }.filter { other ->
            val range = along(other); range.start < span.endInclusive && range.endInclusive > span.start
        }.mapNotNull { other ->
            val xs = across(other)
            if (forward) xs.min().takeIf { it > position + 1e-4f } else xs.max().takeIf { it < position - 1e-4f }
        }.let { edges -> if (forward) edges.minOrNull() else edges.maxOrNull() }
    }

    /** The page edge side [index] of [frame] faces, or null when it already lies on it or is degenerate. */
    fun outwardSide(frame: ComicFrame, index: Int, pageWidth: Float, pageHeight: Float): PageSide? {
        if (index !in 0 until frame.count) return null
        val next = (index + 1) % frame.count
        val ax = frame.x(index) * pageWidth; val ay = frame.y(index) * pageHeight
        val bx = frame.x(next) * pageWidth; val by = frame.y(next) * pageHeight
        if (hypot(bx - ax, by - ay) < 1f) return null
        val cx = (0 until frame.count).sumOf { frame.x(it).toDouble() }.toFloat() / frame.count * pageWidth
        val cy = (0 until frame.count).sumOf { frame.y(it).toDouble() }.toFloat() / frame.count * pageHeight
        val mx = (ax + bx) / 2f; val my = (ay + by) / 2f
        val side = if (kotlin.math.abs(bx - ax) < kotlin.math.abs(by - ay)) { if (mx < cx) PageSide.LEFT else PageSide.RIGHT }
            else { if (my < cy) PageSide.TOP else PageSide.BOTTOM }
        val there = when (side) {
            PageSide.LEFT -> frame.x(index) <= EDGE_SLACK && frame.x(next) <= EDGE_SLACK
            PageSide.RIGHT -> frame.x(index) >= 1f - EDGE_SLACK && frame.x(next) >= 1f - EDGE_SLACK
            PageSide.TOP -> frame.y(index) <= EDGE_SLACK && frame.y(next) <= EDGE_SLACK
            PageSide.BOTTOM -> frame.y(index) >= 1f - EDGE_SLACK && frame.y(next) >= 1f - EDGE_SLACK
        }
        return side.takeUnless { there }
    }

    private const val EDGE_SLACK = 1e-3f
}

enum class PageSide { LEFT, RIGHT, TOP, BOTTOM }
