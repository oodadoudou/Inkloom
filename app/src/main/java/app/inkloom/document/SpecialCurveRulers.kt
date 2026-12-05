package app.inkloom.document

import app.inkloom.settings.PolylineCurve
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * CSP's parallel, multiple and radial curve rulers. The reference curve runs through three points
 * (start, middle, end); each mode turns it into a family of curves, and a stroke follows the member
 * of the family that passes through its pen-down point.
 */
object SpecialCurveRulers {
    val CURVE_MODES = setOf(SpecialRulerMode.PARALLEL_CURVE, SpecialRulerMode.MULTIPLE_CURVE, SpecialRulerMode.RADIAL_CURVE)
    private const val SAMPLES = 48
    private const val MAX_GUIDES = 40

    fun defaultCurve(centerX: Float, centerY: Float) = listOf(
        SpecialRulerPoint(centerX - .25f, centerY + .06f),
        SpecialRulerPoint(centerX, centerY - .06f),
        SpecialRulerPoint(centerX + .25f, centerY + .06f),
    )

    /**
     * Finite points kept near the page: three for the curve through start, middle and end ([kind] null),
     * two or more placed with a Curve; anything else becomes the default curve.
     */
    fun normalizedCurve(curve: List<SpecialRulerPoint>, centerX: Float, centerY: Float, kind: PolylineCurve? = null): List<SpecialRulerPoint> =
        if ((if (kind == null) curve.size != 3 else curve.size < 2) || curve.any { !it.x.isFinite() || !it.y.isFinite() }) defaultCurve(centerX, centerY)
        else curve.map { SpecialRulerPoint(it.x.coerceIn(-2f, 3f), it.y.coerceIn(-2f, 3f)) }

    /** Stored form: x and y of each point in turn. */
    fun flatten(curve: List<SpecialRulerPoint>): List<Float> = curve.flatMap { listOf(it.x, it.y) }

    fun unflatten(values: List<Float>): List<SpecialRulerPoint> =
        if (values.size < 4 || values.size % 2 != 0) emptyList() else values.chunked(2).map { SpecialRulerPoint(it[0], it[1]) }

    fun encode(values: List<Float>): String = values.joinToString(",")

    fun decode(text: String?): List<Float> =
        text?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }?.takeIf { it.size >= 4 && it.size % 2 == 0 && it.all(Float::isFinite) } ?: emptyList()

    /**
     * The reference curve in pixels: the placed points joined by CSP's Curve ([kind]), or without one
     * a quadratic whose middle point lies on the curve.
     */
    fun reference(curve: List<SpecialRulerPoint>, width: Float, height: Float, kind: PolylineCurve? = null): List<SpecialRulerPoint> {
        if (kind != null || curve.size != 3) {
            val px = FloatArray(curve.size * 2) { i -> if (i % 2 == 0) curve[i / 2].x * width else curve[i / 2].y * height }
            val line = FigureInputGeometry.joined(px, kind ?: PolylineCurve.SPLINE, closed = false)
            return List(line.size / 2) { SpecialRulerPoint(line[it * 2], line[it * 2 + 1]) }
        }
        val (a, m, b) = curve.map { SpecialRulerPoint(it.x * width, it.y * height) }
        val cx = 2f * m.x - (a.x + b.x) / 2f
        val cy = 2f * m.y - (a.y + b.y) / 2f
        return List(SAMPLES + 1) { index ->
            val t = index.toFloat() / SAMPLES
            val u = 1f - t
            SpecialRulerPoint(u * u * a.x + 2f * u * t * cx + t * t * b.x, u * u * a.y + 2f * u * t * cy + t * t * b.y)
        }
    }

    /** [line] continued straight past both ends by [reach] pixels, so strokes may run beyond the curve. */
    fun extended(line: List<SpecialRulerPoint>, reach: Float): List<SpecialRulerPoint> {
        if (line.size < 2) return line
        fun beyond(from: SpecialRulerPoint, to: SpecialRulerPoint): SpecialRulerPoint {
            val length = hypot(to.x - from.x, to.y - from.y)
            if (length <= 1e-4f) return to
            return SpecialRulerPoint(to.x + (to.x - from.x) / length * reach, to.y + (to.y - from.y) / length * reach)
        }
        return listOf(beyond(line[1], line[0])) + line + beyond(line[line.size - 2], line.last())
    }

    /** Nearest point of a polyline, with the left-hand unit normal of its segment. */
    data class Nearest(val point: SpecialRulerPoint, val distance: Float, val normalX: Float, val normalY: Float)

    fun nearest(line: List<SpecialRulerPoint>, x: Float, y: Float): Nearest? {
        var best: Nearest? = null
        for (index in 0 until line.size - 1) {
            val a = line[index]; val b = line[index + 1]
            val dx = b.x - a.x; val dy = b.y - a.y
            val lengthSquared = dx * dx + dy * dy
            if (lengthSquared <= 1e-8f) continue
            val t = (((x - a.x) * dx + (y - a.y) * dy) / lengthSquared).coerceIn(0f, 1f)
            val px = a.x + dx * t; val py = a.y + dy * t
            val distance = hypot(x - px, y - py)
            if (best == null || distance < best.distance) {
                val length = kotlin.math.sqrt(lengthSquared)
                best = Nearest(SpecialRulerPoint(px, py), distance, -dy / length, dx / length)
            }
        }
        return best
    }

    fun translated(line: List<SpecialRulerPoint>, dx: Float, dy: Float) = line.map { SpecialRulerPoint(it.x + dx, it.y + dy) }

    /** Each vertex moved [distance] pixels along its left-hand normal: a curve at a constant distance. */
    fun offset(line: List<SpecialRulerPoint>, distance: Float): List<SpecialRulerPoint> = line.mapIndexed { index, point ->
        val before = line[(index - 1).coerceAtLeast(0)]
        val after = line[(index + 1).coerceAtMost(line.size - 1)]
        val tx = after.x - before.x; val ty = after.y - before.y
        val length = hypot(tx, ty)
        if (length <= 1e-4f) point else SpecialRulerPoint(point.x - ty / length * distance, point.y + tx / length * distance)
    }

    /** [line] turned by [radians] and scaled by [scale] about ([ox], [oy]). */
    fun similarity(line: List<SpecialRulerPoint>, ox: Float, oy: Float, radians: Float, scale: Float): List<SpecialRulerPoint> {
        val c = cos(radians) * scale; val s = sin(radians) * scale
        return line.map { p ->
            val dx = p.x - ox; val dy = p.y - oy
            SpecialRulerPoint(ox + dx * c - dy * s, oy + dx * s + dy * c)
        }
    }

    /** The member of the family through ([x], [y]), in pixels, or null when none exists. */
    fun familyCurve(state: SpecialRulerState, x: Float, y: Float, width: Float, height: Float): List<SpecialRulerPoint>? {
        val normalized = state.normalized()
        val reference = reference(normalized.curve, width, height, normalized.curveKind)
        val line = extended(reference, (width + height) * 4f)
        return when (normalized.mode) {
            SpecialRulerMode.PARALLEL_CURVE -> nearest(line, x, y)?.let { translated(line, x - it.point.x, y - it.point.y) }
            SpecialRulerMode.MULTIPLE_CURVE -> nearest(line, x, y)?.let { hit ->
                offset(line, (x - hit.point.x) * hit.normalX + (y - hit.point.y) * hit.normalY)
            }
            SpecialRulerMode.RADIAL_CURVE -> radialMatch(reference, normalized.centerX * width, normalized.centerY * height, x, y)
                ?.let { (radians, scale) -> similarity(line, normalized.centerX * width, normalized.centerY * height, radians, scale) }
            else -> null
        }
    }

    /**
     * The turn and scale about the centre that carry the reference curve through ([x], [y]): the
     * curve point at the same distance from the centre needing the smallest turn, else the
     * closest end, scaled to reach.
     */
    fun radialMatch(reference: List<SpecialRulerPoint>, ox: Float, oy: Float, x: Float, y: Float): Pair<Float, Float>? {
        val radius = hypot(x - ox, y - oy)
        if (radius <= 1e-3f || reference.isEmpty()) return null
        val target = atan2(y - oy, x - ox)
        fun turn(p: SpecialRulerPoint): Float {
            var delta = target - atan2(p.y - oy, p.x - ox)
            while (delta > PI) delta -= (2 * PI).toFloat()
            while (delta < -PI) delta += (2 * PI).toFloat()
            return delta
        }
        val radii = reference.map { hypot(it.x - ox, it.y - oy) }
        val crossings = (0 until reference.size - 1).mapNotNull { index ->
            val r0 = radii[index]; val r1 = radii[index + 1]
            if ((radius - r0) * (radius - r1) > 0f || r0 == r1) return@mapNotNull null
            val t = (radius - r0) / (r1 - r0)
            val a = reference[index]; val b = reference[index + 1]
            SpecialRulerPoint(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }
        crossings.minByOrNull { abs(turn(it)) }?.let { return turn(it) to 1f }
        val end = listOf(reference.first(), reference.last()).minBy { abs(hypot(it.x - ox, it.y - oy) - radius) }
        val endRadius = hypot(end.x - ox, end.y - oy)
        if (endRadius <= 1e-3f) return null
        return turn(end) to radius / endRadius
    }

    fun constraint(state: SpecialRulerState, startX: Float, startY: Float, pageWidth: Float, pageHeight: Float): SpecialRulerConstraint? =
        familyCurve(state, startX * pageWidth, startY * pageHeight, pageWidth, pageHeight)?.let { CurveConstraint(it, pageWidth, pageHeight) }

    /** Curves drawn on the canvas: copies [spacingPx] apart, or every 15° for the radial ruler. */
    fun guideFamily(state: SpecialRulerState, width: Float, height: Float, spacingPx: Float): List<List<SpecialRulerPoint>> {
        val normalized = state.normalized()
        if (width <= 0f || height <= 0f) return emptyList()
        val reference = reference(normalized.curve, width, height, normalized.curveKind)
        val line = extended(reference, (width + height) * 1.5f)
        val spacing = spacingPx.coerceAtLeast(8f)
        val count = ((width + height) / spacing).toInt().coerceIn(1, MAX_GUIDES)
        return when (normalized.mode) {
            SpecialRulerMode.PARALLEL_CURVE -> {
                val a = reference.first(); val b = reference.last()
                val chord = hypot(b.x - a.x, b.y - a.y).takeIf { it > 1e-3f } ?: 1f
                val nx = -(b.y - a.y) / chord; val ny = (b.x - a.x) / chord
                (-count..count).map { k -> translated(line, nx * spacing * k, ny * spacing * k) }
            }
            SpecialRulerMode.MULTIPLE_CURVE -> (-count..count).map { k -> offset(line, spacing * k) }
            SpecialRulerMode.RADIAL_CURVE -> List(24) { k ->
                similarity(reference, normalized.centerX * width, normalized.centerY * height, (k * PI / 12).toFloat(), 1f)
            }
            else -> emptyList()
        }
    }

    /** The handle of a curve point: its start, its end, or one of the points between them. */
    private fun handleOf(index: Int, count: Int) = when (index) { 0 -> SpecialRulerHandle.CURVE_START; count - 1 -> SpecialRulerHandle.CURVE_END; else -> SpecialRulerHandle.CURVE_MIDDLE }

    fun hitHandle(state: SpecialRulerState, x: Float, y: Float, width: Float, height: Float, radiusPx: Float): SpecialRulerHandle? {
        state.curve.forEachIndexed { index, point ->
            if (hypot(x - point.x * width, y - point.y * height) <= radiusPx) return handleOf(index, state.curve.size)
        }
        if (state.mode != SpecialRulerMode.RADIAL_CURVE) return null
        return SpecialRulerHandle.CENTER.takeIf { hypot(x - state.centerX * width, y - state.centerY * height) <= radiusPx }
    }

    fun moveCurveHandle(state: SpecialRulerState, handle: SpecialRulerHandle, x: Float, y: Float): SpecialRulerState {
        val last = state.curve.lastIndex
        val index = when (handle) {
            SpecialRulerHandle.CURVE_START -> 0
            // Of the points between the ends, the one under the pen (it moves with the pen).
            SpecialRulerHandle.CURVE_MIDDLE -> (1 until last).minByOrNull { hypot(state.curve[it].x - x, state.curve[it].y - y) } ?: return state
            SpecialRulerHandle.CURVE_END -> last
            else -> return state
        }
        return state.copy(curve = state.curve.mapIndexed { i, p -> if (i == index) SpecialRulerPoint(x, y) else p }).normalized()
    }
}

private class CurveConstraint(
    private val line: List<SpecialRulerPoint>,
    private val pageWidth: Float,
    private val pageHeight: Float,
) : SpecialRulerConstraint {
    override fun apply(x: Float, y: Float): RulerGuidePoint {
        val hit = SpecialCurveRulers.nearest(line, x * pageWidth, y * pageHeight) ?: return RulerGuidePoint(x, y)
        return RulerGuidePoint((hit.point.x / pageWidth).coerceIn(0f, 1f), (hit.point.y / pageHeight).coerceIn(0f, 1f))
    }
}
