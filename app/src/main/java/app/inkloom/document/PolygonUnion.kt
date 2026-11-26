package app.inkloom.document

/**
 * The outer outline of two simple polygons joined together (Weiler–Atherton): walk one outline from
 * a point surely on the union's edge and change to the other outline at every crossing.
 */
object PolygonUnion {
    fun union(first: List<ShapeVertex>, second: List<ShapeVertex>): List<ShapeVertex> {
        if (first.size < 3) return second
        if (second.size < 3) return first
        var other = oriented(second)
        repeat(NUDGES) { attempt ->
            walk(oriented(first), other)?.let { return it }
            // A crossing landed on a corner: move the second outline by a hair and try again.
            other = other.map { ShapeVertex(it.x + NUDGE * (attempt + 1), it.y + NUDGE * .7f * (attempt + 1)) }
        }
        return first
    }

    private class Crossing(val point: ShapeVertex, val edgeA: Int, val alongA: Float, val edgeB: Int, val alongB: Float)

    /** Null when a crossing is too close to a corner to tell which way the outlines go. */
    private fun walk(a: List<ShapeVertex>, b: List<ShapeVertex>): List<ShapeVertex>? {
        val crossings = mutableListOf<Crossing>()
        for (i in a.indices) for (j in b.indices) {
            val p = a[i]; val q = a[(i + 1) % a.size]; val r = b[j]; val s = b[(j + 1) % b.size]
            val rx = q.x - p.x; val ry = q.y - p.y; val sx = s.x - r.x; val sy = s.y - r.y
            val denominator = rx * sy - ry * sx
            if (kotlin.math.abs(denominator) < 1e-9f) continue
            val t = ((r.x - p.x) * sy - (r.y - p.y) * sx) / denominator
            val u = ((r.x - p.x) * ry - (r.y - p.y) * rx) / denominator
            if (t < -EDGE || t > 1 + EDGE || u < -EDGE || u > 1 + EDGE) continue
            if (t < EDGE || t > 1 - EDGE || u < EDGE || u > 1 - EDGE) return null
            crossings += Crossing(ShapeVertex(p.x + t * rx, p.y + t * ry), i, t, j, u)
        }
        if (crossings.isEmpty()) return when {
            contains(a, b[0]) -> a
            contains(b, a[0]) -> b
            else -> a
        }
        val sequenceA = sequence(a, crossings, { it.edgeA }, { it.alongA })
        val sequenceB = sequence(b, crossings, { it.edgeB }, { it.alongB })
        val sequences = listOf(sequenceA, sequenceB)
        val positions = listOf(sequenceA, sequenceB).map { nodes ->
            nodes.withIndex().filter { it.value.second != null }.associate { it.value.second!! to it.index }
        }
        // The leftmost corner of either outline is on the union's edge.
        val leftA = a.indices.minWith(compareBy({ a[it].x }, { a[it].y }))
        val leftB = b.indices.minWith(compareBy({ b[it].x }, { b[it].y }))
        var polygon = if (a[leftA].x <= b[leftB].x) 0 else 1
        val startVertex = if (polygon == 0) a[leftA] else b[leftB]
        var index = sequences[polygon].indexOfFirst { it.second == null && it.first === startVertex }
        val start = polygon to index
        val result = mutableListOf<ShapeVertex>()
        val limit = (sequenceA.size + sequenceB.size) * 2
        do {
            val (point, crossing) = sequences[polygon][index]
            result += point
            if (crossing != null) {
                polygon = 1 - polygon
                index = positions[polygon].getValue(crossing)
            }
            index = (index + 1) % sequences[polygon].size
            if (result.size > limit) return null
        } while ((polygon to index) != start)
        return result
    }

    /** The outline's corners with the crossings put in order along each edge. */
    private fun sequence(polygon: List<ShapeVertex>, crossings: List<Crossing>, edge: (Crossing) -> Int,
                         along: (Crossing) -> Float): List<Pair<ShapeVertex, Crossing?>> {
        val byEdge = crossings.groupBy(edge)
        return polygon.indices.flatMap { i ->
            listOf(polygon[i] to null) + byEdge[i].orEmpty().sortedBy(along).map { it.point to it }
        }
    }

    /** The same outline, turning the same way as every other (positive signed area). */
    fun oriented(polygon: List<ShapeVertex>): List<ShapeVertex> = if (signedArea(polygon) < 0f) polygon.asReversed().toList() else polygon

    fun signedArea(polygon: List<ShapeVertex>): Float = polygon.indices.sumOf { i ->
        val p = polygon[i]; val q = polygon[(i + 1) % polygon.size]
        (p.x * q.y - q.x * p.y).toDouble()
    }.toFloat() / 2f

    fun contains(polygon: List<ShapeVertex>, point: ShapeVertex): Boolean {
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val a = polygon[i]; val b = polygon[j]
            if ((a.y > point.y) != (b.y > point.y) && point.x < (b.x - a.x) * (point.y - a.y) / (b.y - a.y) + a.x) inside = !inside
            j = i
        }
        return inside
    }

    private const val EDGE = 1e-5f
    private const val NUDGE = 1e-3f
    private const val NUDGES = 4
}
