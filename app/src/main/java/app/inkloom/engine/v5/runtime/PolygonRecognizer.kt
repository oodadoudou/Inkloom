package app.inkloom.engine.v5.runtime

import kotlin.math.*

/**
 * Held strokes of straight segments joined at sharp corners: open polylines, and closed triangles,
 * rectangles and other polygons. Every segment must be straight on its own, so smooth curves and
 * loops are left to the curve, arc and ellipse fits.
 */
internal object PolygonRecognizer {
    /** Two or more straight segments; null for one segment or anything curved. */
    fun open(samples: List<RawDocumentSample>, lengths: FloatArray): HeldPolyline? {
        val corners = corners(samples, lengths, closed = false) ?: return null
        if (corners.size < 3) return null
        return HeldPolyline(corners.map { samples[it].x to samples[it].y }, closed = false)
    }

    /**
     * A closed loop of straight sides: three become a triangle (equilateral when nearly so), four with
     * nearly right angles a rectangle (a square when nearly so), others a closed polyline.
     */
    fun closed(samples: List<RawDocumentSample>, lengths: FloatArray): HeldPolyline? {
        val corners = corners(samples, lengths, closed = true) ?: return null
        if (corners.size !in 3..MAX_CORNERS) return null
        // Start at the corner nearest where the pen started, going the way it went.
        val start = corners.indices.minBy { hypot(samples[corners[it]].x - samples[0].x, samples[corners[it]].y - samples[0].y) }
        val points = (corners.indices).map { samples[corners[(start + it) % corners.size]].let { s -> s.x to s.y } }
        return when (points.size) {
            3 -> triangle(points)
            4 -> rectangle(points) ?: HeldPolyline(points, closed = true)
            else -> HeldPolyline(points, closed = true)
        }
    }

    /** Sample indices of the corners, or null when a side is curved or too short. */
    private fun corners(samples: List<RawDocumentSample>, lengths: FloatArray, closed: Boolean): List<Int>? {
        val length = lengths.last()
        val vertices = simplify(samples, max(1.5f, length * .02f)).toMutableList()
        // A loop's last point meets its first: it is not a corner of its own.
        if (closed) vertices.removeAt(vertices.lastIndex)
        while (true) {
            val count = vertices.size
            if (count < if (closed) 3 else 2) return null
            val candidates = if (closed) 0 until count else 1 until count - 1
            val gentlest = candidates.minByOrNull { turn(samples, vertices[(it - 1 + count) % count], vertices[it], vertices[(it + 1) % count]) } ?: break
            if (turn(samples, vertices[(gentlest - 1 + count) % count], vertices[gentlest], vertices[(gentlest + 1) % count]) >= MIN_TURN) break
            vertices.removeAt(gentlest)
        }
        if (vertices.size > MAX_CORNERS + if (closed) 0 else 1) return null
        val minimumSide = length * MIN_SIDE
        val sides = vertices.size - if (closed) 0 else 1
        for (k in 0 until sides) {
            val a = vertices[k]; val b = vertices[(k + 1) % vertices.size]
            val chord = hypot(samples[b].x - samples[a].x, samples[b].y - samples[a].y)
            if (chord < minimumSide) return null
            // A closing side runs from its corner to the end of the stroke, then from the start.
            val between = if (b > a) (a..b).toList() else (a..samples.lastIndex) + (0..b)
            if (between.maxOf { distance(samples[it], samples[a], samples[b]) } > max(1.5f, chord * STRAIGHTNESS)) return null
        }
        return vertices
    }

    private fun triangle(points: List<Pair<Float, Float>>): HeldPolyline {
        val sides = points.indices.map { i -> points[i].let { (x, y) -> points[(i + 1) % 3].let { (u, v) -> hypot(u - x, v - y) } } }
        if (sides.max() > sides.min() * EQUAL_SIDES) return HeldPolyline(points, closed = true, kind = StrokeRegularizer.Kind.TRIANGLE)
        val cx = points.sumOf { it.first.toDouble() }.toFloat() / 3f; val cy = points.sumOf { it.second.toDouble() }.toFloat() / 3f
        val radius = points.sumOf { hypot(it.first - cx, it.second - cy).toDouble() }.toFloat() / 3f
        val start = atan2(points[0].second - cy, points[0].first - cx)
        // Keep the drawing direction: the signed area says which way round the pen went.
        val direction = if (signedArea(points) >= 0f) 1f else -1f
        val equilateral = (0 until 3).map { i -> (start + direction * i * 2f * PI.toFloat() / 3f).let { a -> cx + radius * cos(a) to cy + radius * sin(a) } }
        return HeldPolyline(equilateral, closed = true, kind = StrokeRegularizer.Kind.TRIANGLE)
    }

    /** The rectangle the four corners outline, or null when its angles are far from right angles. */
    private fun rectangle(points: List<Pair<Float, Float>>): HeldPolyline? {
        for (i in 0 until 4) {
            val (ax, ay) = points[(i + 3) % 4]; val (bx, by) = points[i]; val (cx, cy) = points[(i + 1) % 4]
            val angle = Math.toDegrees(angleBetween(bx - ax, by - ay, cx - bx, cy - by).toDouble())
            if (abs(angle - 90.0) > RIGHT_ANGLE_TOLERANCE) return null
        }
        // The sides' direction, averaged modulo a quarter turn; nearly level rectangles become level.
        var sx = 0.0; var sy = 0.0
        for (i in 0 until 4) {
            val a = 4.0 * atan2((points[(i + 1) % 4].second - points[i].second).toDouble(), (points[(i + 1) % 4].first - points[i].first).toDouble())
            sx += cos(a); sy += sin(a)
        }
        var rotation = (atan2(sy, sx) / 4.0).toFloat()
        if (abs(rotation) < Math.toRadians(LEVEL_TOLERANCE).toFloat()) rotation = 0f
        val c = cos(rotation); val s = sin(rotation)
        val mx = points.sumOf { it.first.toDouble() }.toFloat() / 4f; val my = points.sumOf { it.second.toDouble() }.toFloat() / 4f
        val us = points.map { (x, y) -> (x - mx) * c + (y - my) * s }.sorted()
        val vs = points.map { (x, y) -> -(x - mx) * s + (y - my) * c }.sorted()
        var halfWidth = ((us[2] + us[3]) - (us[0] + us[1])) / 4f; var halfHeight = ((vs[2] + vs[3]) - (vs[0] + vs[1])) / 4f
        val centerU = (us.sum()) / 4f; val centerV = vs.sum() / 4f
        if (max(halfWidth, halfHeight) < min(halfWidth, halfHeight) * EQUAL_SIDES) { halfWidth = (halfWidth + halfHeight) / 2f; halfHeight = halfWidth }
        // Each corner of the drawing keeps its quadrant, so the start and the direction are kept.
        val corners = points.map { (x, y) ->
            val u = if ((x - mx) * c + (y - my) * s >= centerU) centerU + halfWidth else centerU - halfWidth
            val v = if (-(x - mx) * s + (y - my) * c >= centerV) centerV + halfHeight else centerV - halfHeight
            mx + u * c - v * s to my + u * s + v * c
        }
        if (corners.distinct().size < 4) return null
        return HeldPolyline(corners, closed = true, kind = StrokeRegularizer.Kind.RECTANGLE)
    }

    /** Ramer–Douglas–Peucker: indices of the samples that keep the stroke within [tolerance]. */
    private fun simplify(samples: List<RawDocumentSample>, tolerance: Float): List<Int> {
        val keep = BooleanArray(samples.size).also { it[0] = true; it[samples.lastIndex] = true }
        val stack = ArrayDeque<Pair<Int, Int>>().apply { add(0 to samples.lastIndex) }
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast()
            var worst = 0f; var index = -1
            for (i in a + 1 until b) {
                val d = distance(samples[i], samples[a], samples[b])
                if (d > worst) { worst = d; index = i }
            }
            if (index >= 0 && worst > tolerance) { keep[index] = true; stack.add(a to index); stack.add(index to b) }
        }
        return samples.indices.filter { keep[it] }
    }

    /** Direction change at [b] going from [a] to [c], in degrees. */
    private fun turn(samples: List<RawDocumentSample>, a: Int, b: Int, c: Int): Float =
        Math.toDegrees(angleBetween(samples[b].x - samples[a].x, samples[b].y - samples[a].y,
            samples[c].x - samples[b].x, samples[c].y - samples[b].y).toDouble()).toFloat()

    private fun angleBetween(ax: Float, ay: Float, bx: Float, by: Float): Float {
        val lengths = hypot(ax, ay) * hypot(bx, by)
        if (lengths < 1e-6f) return 0f
        return acos(((ax * bx + ay * by) / lengths).coerceIn(-1f, 1f))
    }

    /** Distance from [p] to the segment [a]–[b]. */
    private fun distance(p: RawDocumentSample, a: RawDocumentSample, b: RawDocumentSample): Float {
        val dx = b.x - a.x; val dy = b.y - a.y
        val squared = dx * dx + dy * dy
        val t = if (squared < 1e-6f) 0f else (((p.x - a.x) * dx + (p.y - a.y) * dy) / squared).coerceIn(0f, 1f)
        return hypot(p.x - (a.x + dx * t), p.y - (a.y + dy * t))
    }

    private fun signedArea(points: List<Pair<Float, Float>>): Float =
        points.indices.sumOf { i -> points[i].let { (x, y) -> points[(i + 1) % points.size].let { (u, v) -> (x * v - u * y).toDouble() } } }.toFloat() / 2f

    /** Corners turn at least this many degrees; gentler bends belong to curves. */
    private const val MIN_TURN = 25f
    /** Each side bows out by at most this share of its length. */
    private const val STRAIGHTNESS = .04f
    /** Each side is at least this share of the stroke. */
    private const val MIN_SIDE = .05f
    private const val MAX_CORNERS = 8
    private const val RIGHT_ANGLE_TOLERANCE = 25.0
    private const val LEVEL_TOLERANCE = 6.0
    /** Sides within this ratio count as equal (equilateral triangle, square). */
    private const val EQUAL_SIDES = 1.12f
}
