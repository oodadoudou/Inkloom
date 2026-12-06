package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * CSP's focus, speed and flash line settings as the sub tools draw them. Lengths are page pixels,
 * disarrays and tapers 0..1. [points] is the reference line drawn as a curve (page fractions, x, y, …):
 * closed round the centre for focus and flash lines, the line the speed lines cross for speed lines.
 * Without it focus and flash lines start on the layer's ellipse.
 */
@Serializable
data class EffectLineShape(
    val points: List<Float>? = null,
    /** The reference curve runs smoothly through [points] (CSP's curve reference line) rather than straight between them. */
    val smooth: Boolean = false,
    /** Speed lines: the reference joins [points] as quadratic (2) or cubic (3) Bezier segments (anchor, control…, anchor); 0 is none. */
    val bezierOrder: Int = 0,
    /** Gap of line by angle (degrees about the centre), or by distance along the reference line when null. */
    val gapAngle: Float? = 2f,
    val gapDistance: Float = 10f,
    /** Speed lines' Maximum number of lines. */
    val maxLines: Int = 200,
    val length: Float = 500f,
    val sizeDisarray: Float = 0f,
    /** Gap from reference position. */
    val startGap: Float = 0f,
    /** Starting and ending by percentage; 0 is off. */
    val taperIn: Float = 1f,
    val taperOut: Float = 0f,
    /** Uneven reference position: spikes of this height (as many as the layer's uneven count). */
    val jagHeight: Float = 0f,
    /** Make curve: the lines bow sideways by this share of their length. */
    val makeCurve: Boolean = false,
    val bend: Float = 0f,
    /** Make curve's control points of older layers, by line number; [placedBends] replaces them. */
    val bends: Map<Int, Float> = emptyMap(),
    /** Make curve's control point of each line dragged with the Object tool, kept by where the line is so it stays with it when the gap or the number of lines changes; others use [bend]. */
    val placedBends: List<PlacedBend> = emptyList(),
    val antiAlias: Boolean = false,
    /** CSP's Anti-aliasing None, Weak, Medium or Strong ([BrushAntiAlias]); older layers have only [antiAlias]. */
    val antiAliasLevel: Int? = null,
) {
    /** The Anti-aliasing level the lines are drawn with. */
    val antiAliasMode: Int get() = antiAliasLevel?.let(BrushAntiAlias::normalize) ?: if (antiAlias) BrushAntiAlias.MEDIUM else BrushAntiAlias.NONE
}

/** A Make curve control point at [place] (a share of the turn round the centre, or of the way along the reference line). */
@Serializable
data class PlacedBend(val place: Float, val bend: Float)

/**
 * One line before it is tapered and bent: its number, its start (centre side, or the start of a speed line), its end, its width,
 * and its [place]: a share of the turn round the centre for focus and flash lines, of the way along the reference for speed lines.
 */
internal data class EffectLineAxis(val index: Int, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val width: Float, val place: Float = 0f)

/** Where CSP's sub tools put each line, for [EffectLines.segments]. */
internal object EffectLineShapes {
    private const val CURVE_STEPS = 8
    private const val SAMPLES = 720

    fun segments(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Int, height: Int): List<TaperedSegment> {
        val axes = axes(lines, shape, width.toFloat(), height.toFloat())
        val bends = bends(axes, shape, lines.kind != EffectLineKind.SPEED)
        return axes.flatMap { line(it, shape, bends) }
    }

    /**
     * Make curve's control point of each line by number: older layers' numbered ones, then each placed one on the line
     * nearest its place ([around]: places wrap round the centre).
     */
    fun bends(axes: List<EffectLineAxis>, shape: EffectLineShape, around: Boolean): Map<Int, Float> {
        if (shape.placedBends.isEmpty() || axes.isEmpty()) return shape.bends
        return shape.bends + shape.placedBends.associate { b -> nearest(axes, b.place, around).index to b.bend }
    }

    /** The line whose place is nearest [place]. */
    fun nearest(axes: List<EffectLineAxis>, place: Float, around: Boolean): EffectLineAxis = axes.minBy { a ->
        val d = abs(a.place - place)
        if (around) min(d, 1f - d) else d
    }

    /** Every line the layer draws, straight, on a [width] × [height] page. */
    fun axes(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float): List<EffectLineAxis> {
        val random = Random(lines.seed)
        return when (lines.kind) {
            EffectLineKind.SPEED -> speed(lines, shape, width, height, random)
            else -> radial(lines, shape, width, height, random)
        }
    }

    /** How far [axis]'s middle bows sideways (along its left normal), page pixels, with [bends] from [bends]. */
    fun bow(axis: EffectLineAxis, shape: EffectLineShape, bends: Map<Int, Float>): Float =
        if (shape.makeCurve) (bends[axis.index] ?: shape.bend) * hypot(axis.x1 - axis.x0, axis.y1 - axis.y0) else 0f

    /** One line from its start to its end, tapered and bent. */
    private fun line(axis: EffectLineAxis, shape: EffectLineShape, bends: Map<Int, Float>): List<TaperedSegment> {
        val (_, x0, y0, x1, y1, width) = axis
        val length = hypot(x1 - x0, y1 - y0)
        if (length < .5f || width <= 0f) return emptyList()
        val nx = -(y1 - y0) / length; val ny = (x1 - x0) / length
        val bow = bow(axis, shape, bends)
        val tin = shape.taperIn.coerceIn(0f, 1f); val tout = shape.taperOut.coerceIn(0f, 1f)
        fun widthAt(t: Float): Float {
            val a = if (tin > 0f) (t / tin).coerceIn(0f, 1f) else 1f
            val b = if (tout > 0f) ((1f - t) / tout).coerceIn(0f, 1f) else 1f
            return width * min(a, b)
        }
        fun point(t: Float): Pair<Float, Float> {
            // A quadratic with its control point off the middle by twice the bow passes the middle at the bow.
            val mx = (x0 + x1) / 2f + nx * bow * 2f; val my = (y0 + y1) / 2f + ny * bow * 2f
            val u = 1f - t
            return (u * u * x0 + 2 * u * t * mx + t * t * x1) to (u * u * y0 + 2 * u * t * my + t * t * y1)
        }
        val ts = (listOf(0f, tin, 1f - tout, 1f) + if (bow != 0f) (1 until CURVE_STEPS).map { it / CURVE_STEPS.toFloat() } else emptyList())
            .filter { it in 0f..1f }.distinct().sorted()
        return ts.zipWithNext().mapNotNull { (a, b) ->
            if (b - a < 1e-4f) null else {
                val (ax, ay) = point(a); val (bx, by) = point(b)
                TaperedSegment(ax, ay, widthAt(a), bx, by, widthAt(b))
            }
        }
    }

    private fun thickness(lines: LayerGenerator.EffectLines, shape: EffectLineShape, random: Random): Float =
        lines.thickness.coerceIn(.1f, 500f) * (1f - shape.sizeDisarray.coerceIn(0f, 1f) * random.nextFloat())

    private fun lengthOf(lines: LayerGenerator.EffectLines, shape: EffectLineShape, random: Random): Float =
        shape.length.coerceAtLeast(1f) * (1f - lines.lengthJitter.coerceIn(0f, 1f) * random.nextFloat())

    // ---- Focus and flash lines -------------------------------------------------------------

    /** The reference outline in page pixels, spiky when Uneven reference position is on; closed. */
    fun outline(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float): List<Pair<Float, Float>> {
        val cx = lines.centerX * width; val cy = lines.centerY * height
        val base: List<Pair<Float, Float>> = shape.points?.takeIf { it.size >= 6 }?.chunked(2)?.map { (x, y) -> x * width to y * height }
            ?.let { if (shape.smooth) closedSpline(it) else it }
            ?: run {
                val a = lines.innerWidth.coerceIn(0f, 4f) * width / 2f; val b = lines.innerHeight.coerceIn(0f, 4f) * height / 2f
                (0 until SAMPLES).map { i -> val t = i * 2.0 * PI / SAMPLES; (cx + a * cos(t)).toFloat() to (cy + b * sin(t)).toFloat() }
            }
        val spikes = lines.unevenCount
        if (spikes <= 0 || shape.jagHeight <= 0f) return base
        // Each spike rises the jag height outward from the centre at its middle.
        val total = perimeter(base)
        var walked = 0f
        return base.mapIndexed { i, (x, y) ->
            if (i > 0) walked += hypot(x - base[i - 1].first, y - base[i - 1].second)
            val phase = walked / total.coerceAtLeast(1f) * spikes
            val rise = shape.jagHeight * (1f - 2f * abs(phase - floor(phase) - .5f))
            val d = hypot(x - cx, y - cy).coerceAtLeast(1e-3f)
            (x + (x - cx) / d * rise) to (y + (y - cy) / d * rise)
        }
    }

    private fun perimeter(points: List<Pair<Float, Float>>): Float =
        (points + points.first()).zipWithNext().sumOf { (a, b) -> hypot(b.first - a.first, b.second - a.second).toDouble() }.toFloat()

    /** Where the lines start on the outline: by angle about the centre, or by distance along it, with Disarray. */
    private fun starts(lines: LayerGenerator.EffectLines, shape: EffectLineShape, outline: List<Pair<Float, Float>>, cx: Float, cy: Float,
                       random: Random): List<Pair<Float, Float>> {
        val disarray = lines.gapDisarray.coerceIn(0f, 1f)
        val angle = shape.gapAngle
        if (angle != null) {
            val step = angle.coerceIn(.1f, 90f) * PI.toFloat() / 180f
            val n = (2f * PI.toFloat() / step).toInt().coerceIn(1, EffectLines.MAX_COUNT)
            return (0 until n).mapNotNull { i -> rayHit(outline, cx, cy, i * step + random.nextFloat() * step * disarray) }
        }
        val step = shape.gapDistance.coerceAtLeast(1f)
        val total = perimeter(outline)
        val n = (total / step).toInt().coerceIn(1, EffectLines.MAX_COUNT)
        return (0 until n).map { i -> along(outline, (i * step + random.nextFloat() * step * disarray) % total) }
    }

    /** The outline point [distance] along it. */
    private fun along(points: List<Pair<Float, Float>>, distance: Float): Pair<Float, Float> {
        var left = distance
        (points + points.first()).zipWithNext().forEach { (a, b) ->
            val l = hypot(b.first - a.first, b.second - a.second)
            if (left <= l && l > 0f) { val t = left / l; return (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t) }
            left -= l
        }
        return points.last()
    }

    private const val SPLINE_STEPS = 12

    /** A closed Catmull-Rom spline through [points], as CSP's curve reference line. */
    fun closedSpline(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val n = points.size
        if (n < 3) return points
        return (0 until n).flatMap { i ->
            val p0 = points[(i - 1 + n) % n]; val p1 = points[i]; val p2 = points[(i + 1) % n]; val p3 = points[(i + 2) % n]
            (0 until SPLINE_STEPS).map { s ->
                val t = s / SPLINE_STEPS.toFloat(); val t2 = t * t; val t3 = t2 * t
                fun c(a: Float, b: Float, c: Float, d: Float) = .5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3)
                c(p0.first, p1.first, p2.first, p3.first) to c(p0.second, p1.second, p2.second, p3.second)
            }
        }
    }

    /** An open Catmull-Rom spline through [points] from the first to the last, as CSP's Spline reference line. */
    fun openSpline(points: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val n = points.size
        if (n < 3) return points
        return (0 until n - 1).flatMap { i ->
            val p0 = points[(i - 1).coerceAtLeast(0)]; val p1 = points[i]; val p2 = points[i + 1]; val p3 = points[(i + 2).coerceAtMost(n - 1)]
            (0 until SPLINE_STEPS).map { s ->
                val t = s / SPLINE_STEPS.toFloat(); val t2 = t * t; val t3 = t2 * t
                fun c(a: Float, b: Float, c: Float, d: Float) = .5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3)
                c(p0.first, p1.first, p2.first, p3.first) to c(p0.second, p1.second, p2.second, p3.second)
            }
        } + points.last()
    }

    /** The reference through placed [points] as CSP's Quadratic (order 2) or Cubic (3) Bezier curve. */
    fun bezier(points: List<Pair<Float, Float>>, order: Int): List<Pair<Float, Float>> {
        val flat = FloatArray(points.size * 2) { if (it % 2 == 0) points[it / 2].first else points[it / 2].second }
        val line = FigureInputGeometry.joined(flat, if (order == 2) app.inkloom.settings.PolylineCurve.QUADRATIC else app.inkloom.settings.PolylineCurve.CUBIC, closed = false)
        return List(line.size / 2) { line[it * 2] to line[it * 2 + 1] }
    }

    /** The farthest point where the ray from the centre at [angle] crosses the outline. */
    fun rayHit(points: List<Pair<Float, Float>>, cx: Float, cy: Float, angle: Float): Pair<Float, Float>? {
        val dx = cos(angle); val dy = sin(angle)
        var best = -1f
        (points + points.first()).zipWithNext().forEach { (a, b) ->
            val ex = b.first - a.first; val ey = b.second - a.second
            val den = dx * ey - dy * ex
            if (abs(den) < 1e-9f) return@forEach
            val t = ((a.first - cx) * ey - (a.second - cy) * ex) / den
            val u = ((a.first - cx) * dy - (a.second - cy) * dx) / den
            if (t >= 0f && u in 0f..1f) best = max(best, t)
        }
        return if (best < 0f) null else (cx + dx * best) to (cy + dy * best)
    }

    private fun radial(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float, random: Random): List<EffectLineAxis> {
        val outline = outline(lines, shape, width, height)
        val (cx, cy) = centre(lines, shape, width, height)
        val starts = starts(lines, shape, outline, cx, cy, random)
        val kept = EffectLines.grouped(lines, starts.size, random)
        return starts.withIndex().filter { it.index in kept }.map { (i, p) ->
            val d = hypot(p.first - cx, p.second - cy).coerceAtLeast(1e-3f)
            val ux = (p.first - cx) / d; val uy = (p.second - cy) / d
            val shift = shape.startGap * random.nextFloat()
            val length = lengthOf(lines, shape, random)
            // Distances from the centre along the ray: Reference position puts the reference at the inner side, middle or outer side.
            var (from, to) = when (lines.reference) {
                EffectLineReference.INNER -> d + shift to d + shift + length
                EffectLineReference.MIDDLE -> d + shift - length / 2f to d + shift + length / 2f
                EffectLineReference.OUTER -> d + shift - length to d + shift
            }
            if (lines.extendLines) to = max(to, exit(cx, cy, ux, uy, width, height))
            from = from.coerceAtLeast(0f)
            val place = ((atan2(uy, ux) / (2f * PI.toFloat())) + 1f) % 1f
            EffectLineAxis(i, cx + ux * from, cy + uy * from, cx + ux * to, cy + uy * to, thickness(lines, shape, random), place)
        }
    }

    /** The centre the lines aim at: the layer's centre, or the middle of a drawn reference curve. */
    fun centre(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float): Pair<Float, Float> =
        shape.points?.takeIf { it.size >= 6 }?.chunked(2)?.let { pts -> pts.sumOf { it[0].toDouble() }.toFloat() / pts.size * width to pts.sumOf { it[1].toDouble() }.toFloat() / pts.size * height }
            ?: (lines.centerX * width to lines.centerY * height)

    /** How far the ray from ([x], [y]) along ([ux], [uy]) runs before it leaves the page. */
    private fun exit(x: Float, y: Float, ux: Float, uy: Float, width: Float, height: Float): Float {
        val tx = when { ux > 1e-6f -> (width - x) / ux; ux < -1e-6f -> -x / ux; else -> Float.MAX_VALUE }
        val ty = when { uy > 1e-6f -> (height - y) / uy; uy < -1e-6f -> -y / uy; else -> Float.MAX_VALUE }
        return min(tx, ty).coerceAtLeast(0f)
    }

    // ---- Speed lines -----------------------------------------------------------------------

    /** The reference line in page pixels: the drawn one, or a line across the page's middle at right angles to the lines. */
    fun referenceLine(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float): List<Pair<Float, Float>> =
        shape.points?.takeIf { it.size >= 4 }?.chunked(2)?.map { (x, y) -> x * width to y * height }?.let { if (shape.bezierOrder in 2..3) bezier(it, shape.bezierOrder) else if (shape.smooth) openSpline(it) else it } ?: run {
            val r = (lines.angleDegrees + 90f) * PI.toFloat() / 180f
            val half = hypot(width, height) / 2f
            listOf(width / 2f - cos(r) * half to height / 2f - sin(r) * half, width / 2f + cos(r) * half to height / 2f + sin(r) * half)
        }

    private fun speed(lines: LayerGenerator.EffectLines, shape: EffectLineShape, width: Float, height: Float, random: Random): List<EffectLineAxis> {
        val reference = referenceLine(lines, shape, width, height)
        val total = reference.zipWithNext().sumOf { (a, b) -> hypot(b.first - a.first, b.second - a.second).toDouble() }.toFloat()
        val step = shape.gapDistance.coerceAtLeast(1f)
        val natural = (total / step).toInt() + 1
        val n = natural.coerceIn(1, shape.maxLines.coerceIn(1, EffectLines.MAX_COUNT))
        val radians = lines.angleDegrees * PI.toFloat() / 180f
        val ux = cos(radians); val uy = sin(radians)
        val disarray = lines.gapDisarray.coerceIn(0f, 1f)
        val kept = EffectLines.grouped(lines, n, random)
        // Spread the lines over the whole reference line when the maximum cuts them short.
        val spacing = if (natural > n && n > 1) total / (n - 1) else step
        return (0 until n).filter { it in kept }.map { i ->
            val at = (i * spacing + (random.nextFloat() - .5f) * spacing * disarray).coerceIn(0f, total)
            val (px, py) = open(reference, at)
            val length = lengthOf(lines, shape, random)
            val shift = shape.startGap * random.nextFloat()
            var (from, to) = when (lines.reference) {
                EffectLineReference.INNER -> shift to shift + length
                EffectLineReference.MIDDLE -> shift - shape.startGap / 2f - length / 2f to shift - shape.startGap / 2f + length / 2f
                EffectLineReference.OUTER -> -shift - length to -shift
            }
            if (lines.extendLines) {
                if (lines.reference != EffectLineReference.OUTER) to = max(to, exit(px, py, ux, uy, width, height))
                if (lines.reference != EffectLineReference.INNER) from = min(from, -exit(px, py, -ux, -uy, width, height))
            }
            EffectLineAxis(i, px + ux * from, py + uy * from, px + ux * to, py + uy * to, thickness(lines, shape, random), if (total > 0f) at / total else 0f)
        }
    }

    /** The point [distance] along an open polyline. */
    private fun open(points: List<Pair<Float, Float>>, distance: Float): Pair<Float, Float> {
        var left = distance
        points.zipWithNext().forEach { (a, b) ->
            val l = hypot(b.first - a.first, b.second - a.second)
            if (left <= l && l > 0f) { val t = left / l; return (a.first + (b.first - a.first) * t) to (a.second + (b.second - a.second) * t) }
            left -= l
        }
        return points.last()
    }

    /** The angle of the reference line drawn from ([x0], [y0]) to ([x1], [y1]), in degrees. */
    fun angleOf(x0: Float, y0: Float, x1: Float, y1: Float): Float = Math.toDegrees(atan2(y1 - y0, x1 - x0).toDouble()).toFloat()
}
