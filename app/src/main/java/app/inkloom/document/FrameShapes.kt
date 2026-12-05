package app.inkloom.document

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Frame outlines beyond rectangles (CSP's ellipse frame, polyline frame and frame border pen) and
 * combining frames of any shape. Frames are page fractions; distances are page units.
 */
object FrameShapes {
    /** An ellipse frame is stored as this many corners. */
    const val ELLIPSE_SIDES = 48

    /** Frames smaller than this many square page units are taken for a slip of the pen. */
    private const val MIN_AREA = 16f

    /** Per-frame growth steps while combining, so no two grown outlines share an edge exactly. */
    private const val STAGGER = .5f

    /** The ellipse inscribed in the box (page fractions); null when the box is flat. */
    fun ellipse(left: Float, top: Float, right: Float, bottom: Float, pageWidth: Float, pageHeight: Float): ComicFrame? {
        val cx = (left + right) / 2f; val cy = (top + bottom) / 2f
        val rx = abs(right - left) / 2f; val ry = abs(bottom - top) / 2f
        if (rx * pageWidth < 2f || ry * pageHeight < 2f) return null
        return ComicFrame(points = (0 until ELLIPSE_SIDES).flatMap { i ->
            val angle = 2.0 * PI * i / ELLIPSE_SIDES
            listOf(cx + rx * cos(angle).toFloat(), cy + ry * sin(angle).toFloat())
        })
    }

    /** A closed frame through [points] (page fractions); null when it encloses next to nothing. */
    fun polygon(points: List<Pair<Float, Float>>, pageWidth: Float, pageHeight: Float): ComicFrame? {
        val corners = dropRepeats(points.map { (x, y) -> x * pageWidth to y * pageHeight })
        if (corners.size < 3 || abs(area(corners)) < MIN_AREA) return null
        return ComicFrame(points = corners.flatMap { (x, y) -> listOf(x / pageWidth, y / pageHeight) })
    }

    /** True when every turn of the outline goes the same way. */
    fun isConvex(frame: ComicFrame, pageWidth: Float, pageHeight: Float): Boolean {
        val p = corners(frame, pageWidth, pageHeight)
        var sign = 0
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % p.size]; val c = p[(i + 2) % p.size]
            val cross = (b.first - a.first) * (c.second - b.second) - (b.second - a.second) * (c.first - b.first)
            if (abs(cross) < 1e-3f) continue
            val turn = if (cross > 0) 1 else -1
            if (sign == 0) sign = turn else if (turn != sign) return false
        }
        return true
    }

    /**
     * CSP's Combine frames: one frame covering the frames and the gutters between them. Each frame
     * is grown across the gutter, the outlines are joined, and the result is shrunk back, so frames
     * in an L give an L. Frames too far apart to join fall back to their convex hull.
     */
    fun combine(frames: List<ComicFrame>, pageWidth: Float, pageHeight: Float, gutter: Float): ComicFrame {
        require(frames.size >= 2) { "Choose at least two frames to combine" }
        val bridge = gutter / 2f + 1f
        val grown = frames.mapIndexed { i, frame ->
            FrameGeometry.grown(frame, bridge + STAGGER * i / frames.size, pageWidth, pageHeight).map { ShapeVertex(it.first, it.second) }
        }
        val joined = grown.drop(1).fold(grown.first()) { union, next -> PolygonUnion.union(union, next) }
        val covered = frames.all { frame ->
            val c = corners(frame, pageWidth, pageHeight)
            PolygonUnion.contains(joined, ShapeVertex(c.sumOf { it.first.toDouble() }.toFloat() / c.size, c.sumOf { it.second.toDouble() }.toFloat() / c.size))
        }
        if (!covered) return FrameGeometry.combine(frames)
        val outline = simplifyClosed(joined.map { it.x to it.y }, 1f)
        if (outline.size < 3) return FrameGeometry.combine(frames)
        val outer = ComicFrame(frames.first().id, outline.flatMap { (x, y) -> listOf(x / pageWidth, y / pageHeight) })
        val shrunk = simplifyClosed(FrameGeometry.grown(outer, -(bridge + STAGGER / 2f), pageWidth, pageHeight), .75f)
        return polygon(shrunk.map { (x, y) -> x / pageWidth to y / pageHeight }, pageWidth, pageHeight)?.copy(id = frames.first().id, rough = frames.first().rough)
            ?: FrameGeometry.combine(frames)
    }

    /** The outline with corners closer than [tolerance] to the line through their neighbours removed (Douglas–Peucker). */
    fun simplifyClosed(points: List<Pair<Float, Float>>, tolerance: Float): List<Pair<Float, Float>> {
        val loop = dropRepeats(points)
        if (loop.size <= 3) return loop
        // Start at the corner farthest from the middle (surely a real corner), split the loop at the
        // corner farthest from that one, and simplify both halves.
        val cx = loop.sumOf { it.first.toDouble() }.toFloat() / loop.size; val cy = loop.sumOf { it.second.toDouble() }.toFloat() / loop.size
        val start = loop.indices.maxBy { hypot(loop[it].first - cx, loop[it].second - cy) }
        val distinct = loop.drop(start) + loop.take(start)
        val far = distinct.indices.maxBy { hypot(distinct[it].first - distinct[0].first, distinct[it].second - distinct[0].second) }
        val first = simplifyOpen(distinct.subList(0, far + 1), tolerance)
        val second = simplifyOpen(distinct.subList(far, distinct.size) + listOf(distinct[0]), tolerance)
        return first.dropLast(1) + second.dropLast(1)
    }

    /** Douglas–Peucker on an open line; the ends stay. */
    fun simplifyOpen(points: List<Pair<Float, Float>>, tolerance: Float): List<Pair<Float, Float>> {
        if (points.size <= 2) return points
        val keep = BooleanArray(points.size).also { it[0] = true; it[points.lastIndex] = true }
        val stack = ArrayDeque(listOf(0 to points.lastIndex))
        while (stack.isNotEmpty()) {
            val (from, to) = stack.removeLast()
            var worst = -1; var distance = tolerance
            for (i in from + 1 until to) {
                val d = distanceToSegment(points[i], points[from], points[to])
                if (d > distance) { distance = d; worst = i }
            }
            if (worst >= 0) { keep[worst] = true; stack += from to worst; stack += worst to to }
        }
        return points.filterIndexed { i, _ -> keep[i] }
    }

    fun distanceToSegment(p: Pair<Float, Float>, a: Pair<Float, Float>, b: Pair<Float, Float>): Float {
        val dx = b.first - a.first; val dy = b.second - a.second
        val length = dx * dx + dy * dy
        val t = if (length < 1e-9f) 0f else (((p.first - a.first) * dx + (p.second - a.second) * dy) / length).coerceIn(0f, 1f)
        return hypot(p.first - (a.first + dx * t), p.second - (a.second + dy * t))
    }

    fun corners(frame: ComicFrame, pageWidth: Float, pageHeight: Float): List<Pair<Float, Float>> =
        (0 until frame.count).map { frame.x(it) * pageWidth to frame.y(it) * pageHeight }

    fun area(points: List<Pair<Float, Float>>): Float = points.indices.sumOf { i ->
        val a = points[i]; val b = points[(i + 1) % points.size]
        (a.first * b.second - b.first * a.second).toDouble()
    }.toFloat() / 2f

    private fun dropRepeats(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        points.forEach { p -> if (out.isEmpty() || hypot(p.first - out.last().first, p.second - out.last().second) > 1e-3f) out += p }
        while (out.size > 1 && hypot(out.first().first - out.last().first, out.first().second - out.last().second) <= 1e-3f) out.removeAt(out.lastIndex)
        return out
    }
}
