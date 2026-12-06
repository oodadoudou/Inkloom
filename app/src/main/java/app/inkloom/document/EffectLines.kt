package app.inkloom.document

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** A straight piece of an effect line whose width runs from [startWidth] to [endWidth], in pixels. */
data class TaperedSegment(val x0: Float, val y0: Float, val startWidth: Float, val x1: Float, val y1: Float, val endWidth: Float)

/** Builds and rasterizes focus, speed and flash lines for a [width] × [height] page. */
object EffectLines {
    const val MAX_COUNT = 1000

    fun segments(lines: LayerGenerator.EffectLines, width: Int, height: Int): List<TaperedSegment> {
        lines.shape?.let { return EffectLineShapes.segments(lines, it, width, height) }
        val random = Random(lines.seed)
        val count = lines.count.coerceIn(1, MAX_COUNT)
        val jitter = lines.lengthJitter.coerceIn(0f, 1f)
        val thickness = lines.thickness.coerceIn(.5f, 400f)
        return when (lines.kind) {
            EffectLineKind.FOCUS -> radial(lines, width, height, count, random) { angle, inner, outer ->
                val w = thickness * (.6f + .4f * random.nextFloat())
                if (lines.extendLines) {
                    val end = inner + (outer - inner) * jitter * random.nextFloat() * .6f
                    along(lines, width, height, angle, outer, w, end, 0f)
                } else {
                    // Each line is Length of the way out, shortened by Disarray, placed on the reference line by Reference position.
                    val span = (outer - inner) * lines.length.coerceIn(.02f, 1f) * (1f - jitter * random.nextFloat() * .8f)
                    val (from, to) = when (lines.reference) {
                        EffectLineReference.INNER -> inner + span to inner
                        EffectLineReference.MIDDLE -> inner + span / 2f to inner - span / 2f
                        EffectLineReference.OUTER -> inner to inner - span
                    }
                    along(lines, width, height, angle, from, w, to.coerceAtLeast(0f), 0f)
                }
            }
            EffectLineKind.FLASH -> radial(lines, width, height, count, random) { angle, inner, _ ->
                val reach = hypot(width.toFloat(), height.toFloat()) * .25f * (1f - jitter * random.nextFloat())
                val w = thickness * (.6f + .4f * random.nextFloat())
                along(lines, width, height, angle, inner, w, inner + reach, 0f)
            }
            EffectLineKind.SPEED -> speed(lines, width, height, count, jitter, thickness, random)
        }
    }

    /** Lines spread evenly round the centre with jittered angles; [line] makes each from its ellipse and outer radii. */
    private fun radial(lines: LayerGenerator.EffectLines, width: Int, height: Int, count: Int, random: Random,
                       line: (angle: Float, inner: Float, outer: Float) -> TaperedSegment): List<TaperedSegment> {
        val cx = lines.centerX * width; val cy = lines.centerY * height
        val outer = listOf(0f to 0f, width.toFloat() to 0f, 0f to height.toFloat(), width.toFloat() to height.toFloat())
            .maxOf { (x, y) -> hypot(x - cx, y - cy) } + lines.thickness.coerceIn(.5f, 400f)
        val a = (lines.innerWidth.coerceIn(0f, 4f) * width / 2f)
        val b = (lines.innerHeight.coerceIn(0f, 4f) * height / 2f)
        val step = (2.0 * PI / count).toFloat()
        val kept = grouped(lines, count, random)
        val uneven = unevenLines(lines, count, random)
        return (0 until count).filter { it in kept }.map { index ->
            val angle = index * step + random.nextFloat() * step * lines.gapDisarray.coerceIn(0f, 1f)
            val base = ellipseRadius(a, b, angle)
            // Uneven reference position: some lines start further out.
            val inner = if (index in uneven) base + (outer - base) * lines.unevenHeight.coerceIn(0f, 1f) * (.5f + .5f * random.nextFloat()) else base
            line(angle, inner, outer)
        }
    }

    /** CSP's Grouping: the line indices drawn, in groups of [LayerGenerator.EffectLines.grouping] with gaps between. */
    fun grouped(lines: LayerGenerator.EffectLines, count: Int, random: Random): Set<Int> {
        if (lines.grouping <= 0) return (0 until count).toSet()
        val kept = HashSet<Int>()
        var index = 0
        while (index < count) {
            val size = (lines.grouping * (1f - lines.groupingDisarray.coerceIn(0f, 1f) * random.nextFloat())).roundToInt().coerceAtLeast(1)
            repeat(size) { if (index < count) kept += index++ }
            index += lines.groupGap.coerceAtLeast(0)
        }
        return kept
    }

    private fun unevenLines(lines: LayerGenerator.EffectLines, count: Int, random: Random): Set<Int> {
        val n = lines.unevenCount.coerceIn(0, count)
        if (n == 0) return emptySet()
        return (0 until count).shuffled(random).take(n).toSet()
    }

    /** Whether page pixel ([x], [y]) is inside the reference ellipse (Fill center). */
    fun insideCenter(lines: LayerGenerator.EffectLines, width: Int, height: Int, x: Float, y: Float): Boolean {
        val a = lines.innerWidth.coerceIn(0f, 4f) * width / 2f
        val b = lines.innerHeight.coerceIn(0f, 4f) * height / 2f
        if (a <= 0f || b <= 0f) return false
        val dx = (x - lines.centerX * width) / a; val dy = (y - lines.centerY * height) / b
        return dx * dx + dy * dy <= 1f
    }

    /** Distance from the centre to an axis-aligned ellipse with semi-axes [a], [b] at [angle]. */
    fun ellipseRadius(a: Float, b: Float, angle: Float): Float {
        if (a <= 0f || b <= 0f) return 0f
        val c = b * cos(angle); val s = a * sin(angle)
        return a * b / sqrt(c * c + s * s)
    }

    private fun along(lines: LayerGenerator.EffectLines, width: Int, height: Int, angle: Float,
                      from: Float, fromWidth: Float, to: Float, toWidth: Float): TaperedSegment {
        val cx = lines.centerX * width; val cy = lines.centerY * height
        val dx = cos(angle); val dy = sin(angle)
        return TaperedSegment(cx + dx * from, cy + dy * from, fromWidth, cx + dx * to, cy + dy * to, toWidth)
    }

    /** Parallel lines across the page, thick in the middle and pointed at both ends. */
    private fun speed(lines: LayerGenerator.EffectLines, width: Int, height: Int, count: Int, jitter: Float, thickness: Float,
                      random: Random): List<TaperedSegment> {
        val radians = lines.angleDegrees * PI.toFloat() / 180f
        val ux = cos(radians); val uy = sin(radians)
        val nx = -uy; val ny = ux
        val cx = width / 2f; val cy = height / 2f
        val corners = listOf(-cx to -cy, cx to -cy, -cx to cy, cx to cy)
        val acrossMin = corners.minOf { (x, y) -> x * nx + y * ny }; val acrossMax = corners.maxOf { (x, y) -> x * nx + y * ny }
        val alongMin = corners.minOf { (x, y) -> x * ux + y * uy }; val alongMax = corners.maxOf { (x, y) -> x * ux + y * uy }
        val span = alongMax - alongMin
        val kept = grouped(lines, count, random)
        return (0 until count).filter { it in kept }.flatMap {
            val across = acrossMin + (acrossMax - acrossMin) * random.nextFloat()
            val length = span * (1f - jitter * random.nextFloat() * .8f)
            val start = alongMin + (span - length) * random.nextFloat()
            val w = thickness * (.6f + .4f * random.nextFloat())
            fun point(along: Float) = (cx + ux * along + nx * across) to (cy + uy * along + ny * across)
            val (x0, y0) = point(start); val (xm, ym) = point(start + length / 2f); val (x1, y1) = point(start + length)
            listOf(TaperedSegment(x0, y0, 0f, xm, ym, w), TaperedSegment(xm, ym, w, x1, y1, 0f))
        }
    }

    /** Coverage 0–255 of every page pixel, row by row; overlapping lines keep the stronger coverage. */
    fun coverage(lines: LayerGenerator.EffectLines, width: Int, height: Int): ByteArray {
        val out = ByteArray(width * height)
        segments(lines, width, height).forEach { draw(out, width, height, it) }
        // CSP's Anti-aliasing: None puts every pixel in or out, Weak hardens the edge and Strong softens it.
        val mode = lines.shape?.antiAliasMode ?: BrushAntiAlias.MEDIUM
        if (mode != BrushAntiAlias.MEDIUM) for (i in out.indices) {
            val c = out[i].toInt() and 255
            if (c != 0 && c != 255) out[i] = (BrushAntiAlias.shapeCoverage(c / 255f, mode) * 255f).roundToInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    /**
     * Fill center as coverage 0/255, or null when there is none: the reference ellipse, or with CSP's
     * settings the drawn reference curve with its spikes.
     */
    fun fillMask(lines: LayerGenerator.EffectLines, width: Int, height: Int): ByteArray? {
        if (!lines.fillCenter || lines.kind == EffectLineKind.SPEED) return null
        val shape = lines.shape
        val out = ByteArray(width * height)
        if (shape == null) {
            for (y in 0 until height) for (x in 0 until width) if (insideCenter(lines, width, height, x + .5f, y + .5f)) out[y * width + x] = -1
            return out
        }
        // Even-odd scanlines through the outline.
        val outline = EffectLineShapes.outline(lines, shape, width.toFloat(), height.toFloat())
        val edges = (outline + outline.first()).zipWithNext()
        val crossings = ArrayList<Float>()
        for (y in 0 until height) {
            val py = y + .5f
            crossings.clear()
            edges.forEach { (a, b) ->
                if ((a.second <= py) != (b.second <= py)) crossings += a.first + (py - a.second) / (b.second - a.second) * (b.first - a.first)
            }
            crossings.sort()
            var i = 0
            while (i + 1 < crossings.size) {
                val from = ceil(crossings[i] - .5f).toInt().coerceIn(0, width); val to = floor(crossings[i + 1] - .5f).toInt().coerceIn(-1, width - 1)
                for (x in from..to) out[y * width + x] = -1
                i += 2
            }
        }
        return out
    }

    private fun draw(out: ByteArray, width: Int, height: Int, segment: TaperedSegment) {
        val dx = segment.x1 - segment.x0; val dy = segment.y1 - segment.y0
        val lengthSquared = dx * dx + dy * dy
        val reach = max(segment.startWidth, segment.endWidth) / 2f + 1f
        val top = max(0, floor(min(segment.y0, segment.y1) - reach).toInt())
        val bottom = min(height - 1, ceil(max(segment.y0, segment.y1) + reach).toInt())
        for (row in top..bottom) {
            val py = row + .5f
            // The span of t whose points lie within reach of this row, then the columns it covers.
            val (t0, t1) = if (abs(dy) < 1e-4f) 0f to 1f else {
                val a = (py - reach - segment.y0) / dy; val b = (py + reach - segment.y0) / dy
                min(a, b).coerceIn(0f, 1f) to max(a, b).coerceIn(0f, 1f)
            }
            val left = max(0, floor(min(segment.x0 + dx * t0, segment.x0 + dx * t1) - reach).toInt())
            val right = min(width - 1, ceil(max(segment.x0 + dx * t0, segment.x0 + dx * t1) + reach).toInt())
            for (column in left..right) {
                val px = column + .5f
                val t = if (lengthSquared <= 1e-8f) 0f else (((px - segment.x0) * dx + (py - segment.y0) * dy) / lengthSquared).coerceIn(0f, 1f)
                val distance = hypot(px - (segment.x0 + dx * t), py - (segment.y0 + dy * t))
                val half = (segment.startWidth + (segment.endWidth - segment.startWidth) * t) / 2f
                val value = ((half - distance + .5f).coerceIn(0f, 1f) * 255f).roundToInt()
                val index = row * width + column
                if (value > (out[index].toInt() and 255)) out[index] = value.toByte()
            }
        }
    }
}
