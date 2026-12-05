package app.inkloom.document

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Balloon outlines in box pixels: body and tails joined into one outline, with no line where a tail meets the body. */
object BalloonGeometry {
    fun outline(balloon: PageElement.Balloon, width: Float, height: Float): List<ShapeVertex> {
        val body = bodyOf(balloon, width, height)
        val tails = balloon.tails.filterNot { it.rounded }.mapNotNull { tail(it, width, height) }
        return tails.fold(body) { outline, tail -> PolygonUnion.union(outline, tail) }
    }

    /** Every outline the balloon draws: [outline], then the ovals of its rounded tails, each on its own. */
    fun outlines(balloon: PageElement.Balloon, width: Float, height: Float): List<List<ShapeVertex>> =
        listOf(outline(balloon, width, height)) + balloon.tails.filter { it.rounded }.flatMap { roundedTail(it, width, height) }

    /** The body outline of [balloon]: its own drawn outline for [BalloonShape.CUSTOM], else its shape's. */
    fun bodyOf(balloon: PageElement.Balloon, width: Float, height: Float): List<ShapeVertex> {
        balloon.cornerRoundness?.takeIf { balloon.shape == BalloonShape.ROUNDED }?.let { r ->
            return rounded(width, height, r.coerceIn(0f, 1f) * min(width, height) / 2f)
        }
        if (balloon.shape != BalloonShape.CUSTOM || balloon.outline.size < 3) return body(balloon.shape, width, height)
        val points = balloon.outline.map { ShapeVertex(it.x * width, it.y * height) }
        return if (balloon.smooth) spline(points, closed = true) else points
    }

    /** The body outline, clockwise from the right. */
    fun body(shape: BalloonShape, width: Float, height: Float): List<ShapeVertex> {
        val cx = width / 2f; val cy = height / 2f
        val segments = (PI * (width + height) / 2.0 / SEGMENT_PIXELS).toInt().coerceIn(48, 720)
        fun oval(steps: Int, factor: (Double) -> Double) = (0 until steps).map { step ->
            val t = 2.0 * PI * step / steps
            val f = factor(t)
            ShapeVertex((cx + cx * f * cos(t)).toFloat(), (cy + cy * f * sin(t)).toFloat())
        }
        return when (shape) {
            BalloonShape.ELLIPSE, BalloonShape.CUSTOM -> oval(segments) { 1.0 }
            BalloonShape.RECTANGLE -> listOf(ShapeVertex(width, 0f), ShapeVertex(width, height), ShapeVertex(0f, height), ShapeVertex(0f, 0f))
            BalloonShape.ROUNDED -> rounded(width, height, min(width, height) * .22f)
            BalloonShape.CLOUD -> {
                val lobes = (9 + 3 * max(width, height) / min(width, height).coerceAtLeast(1f)).toInt().coerceIn(9, 16)
                val steps = lobes * 16
                oval(steps) { t ->
                    val s = (t * lobes / (2.0 * PI)) % 1.0
                    .84 + .16 * sin(PI * s)
                }
            }
            BalloonShape.FLASH -> {
                val spikes = 22
                (0 until spikes * 2).map { step ->
                    val t = PI * step / spikes
                    val f = if (step % 2 == 0) (if (step % 4 == 0) 1.0 else .9) else .68
                    ShapeVertex((cx + cx * f * cos(t)).toFloat(), (cy + cy * f * sin(t)).toFloat())
                }
            }
        }
    }

    private fun rounded(width: Float, height: Float, radius: Float): List<ShapeVertex> {
        val corners = listOf(
            Triple(width - radius, height - radius, 0.0), Triple(radius, height - radius, PI / 2),
            Triple(radius, radius, PI), Triple(width - radius, radius, 3 * PI / 2))
        return corners.flatMap { (x, y, start) ->
            (0..CORNER_STEPS).map { step ->
                val t = start + PI / 2 * step / CORNER_STEPS
                ShapeVertex((x + radius * cos(t)).toFloat(), (y + radius * sin(t)).toFloat())
            }
        }
    }

    /** A pointed tail from the centre to its tip, or null when the tip is at the centre. */
    fun tail(tail: BalloonTail, width: Float, height: Float): List<ShapeVertex>? {
        val cx = width / 2f; val cy = height / 2f
        if (tail.points.isNotEmpty()) return pathTail(tail, width, height)
        val tx = tail.tipX * width; val ty = tail.tipY * height
        val length = hypot(tx - cx, ty - cy)
        if (length < 1f) return null
        val ux = (tx - cx) / length; val uy = (ty - cy) / length
        val nx = -uy; val ny = ux
        val half = tail.baseWidth.coerceIn(.02f, 1f) * min(width, height) / 2f
        val b1 = ShapeVertex(cx + nx * half, cy + ny * half)
        val b2 = ShapeVertex(cx - nx * half, cy - ny * half)
        val tip = ShapeVertex(tx, ty)
        if (!tail.curved) return listOf(b1, tip, b2)
        val offset = tail.bend.coerceIn(-.6f, .6f) * length
        fun control(a: ShapeVertex, b: ShapeVertex) = ShapeVertex((a.x + b.x) / 2f + nx * offset, (a.y + b.y) / 2f + ny * offset)
        return quad(b1, control(b1, tip), tip) + quad(tip, control(tip, b2), b2).drop(1)
    }

    /** The tail's centre line in box pixels: from the centre through its points to the tip, a spline when curved. */
    fun tailPath(tail: BalloonTail, width: Float, height: Float): List<ShapeVertex> {
        val points = listOf(ShapeVertex(width / 2f, height / 2f)) + tail.points.map { ShapeVertex(it.x * width, it.y * height) } +
            ShapeVertex(tail.tipX * width, tail.tipY * height)
        return if (tail.curved && points.size > 2) spline(points, closed = false) else points
    }

    /** A polyline or spline tail: a wedge along its centre line, narrowing from the base width to a point. */
    private fun pathTail(tail: BalloonTail, width: Float, height: Float): List<ShapeVertex>? {
        val line = tailPath(tail, width, height)
        val lengths = line.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
        val total = lengths.sum()
        if (total < 1f) return null
        val half = tail.baseWidth.coerceIn(.02f, 1f) * min(width, height) / 2f
        var travelled = 0f
        val left = ArrayList<ShapeVertex>(); val right = ArrayList<ShapeVertex>()
        line.forEachIndexed { index, point ->
            if (index > 0) travelled += lengths[index - 1]
            val previous = line[(index - 1).coerceAtLeast(0)]; val next = line[(index + 1).coerceAtMost(line.lastIndex)]
            val dx = next.x - previous.x; val dy = next.y - previous.y
            val length = hypot(dx, dy).coerceAtLeast(1e-3f)
            val w = half * (1f - travelled / total)
            left += ShapeVertex(point.x - dy / length * w, point.y + dx / length * w)
            right += ShapeVertex(point.x + dy / length * w, point.y - dx / length * w)
        }
        return left + right.asReversed().drop(1)
    }

    /** CSP's Rounded tail: ovals along the centre line, from near the body to the tip, each smaller than the last. */
    fun roundedTail(tail: BalloonTail, width: Float, height: Float): List<List<ShapeVertex>> {
        val line = tailPath(tail, width, height)
        val lengths = line.zipWithNext { a, b -> hypot(b.x - a.x, b.y - a.y) }
        val total = lengths.sum()
        if (total < 1f) return emptyList()
        val base = tail.baseWidth.coerceIn(.02f, 1f) * min(width, height) / 2f
        // The first oval starts outside the body: about where an ellipse body ends along the line.
        return (0 until ROUNDED_OVALS).map { index ->
            val t = .45f + .55f * index / (ROUNDED_OVALS - 1f)
            val at = pointAlong(line, lengths, t * total)
            val radius = base * (1f - .6f * index / (ROUNDED_OVALS - 1f)) / 2f
            (0 until OVAL_STEPS).map { step ->
                val a = 2.0 * PI * step / OVAL_STEPS
                ShapeVertex(at.x + (radius * cos(a)).toFloat(), at.y + (radius * .8f * sin(a)).toFloat())
            }
        }
    }

    private fun pointAlong(line: List<ShapeVertex>, lengths: List<Float>, distance: Float): ShapeVertex {
        var left = distance
        lengths.forEachIndexed { index, length ->
            if (left <= length && length > 0f) {
                val t = left / length; val a = line[index]; val b = line[index + 1]
                return ShapeVertex(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
            }
            left -= length
        }
        return line.last()
    }

    /** A Catmull-Rom curve through [points]: CSP's spline, sampled. */
    fun spline(points: List<ShapeVertex>, closed: Boolean): List<ShapeVertex> {
        if (points.size < 3) return points
        val n = points.size
        fun at(i: Int) = if (closed) points[(i % n + n) % n] else points[i.coerceIn(0, n - 1)]
        val segments = if (closed) n else n - 1
        val out = ArrayList<ShapeVertex>(segments * SPLINE_STEPS + 1)
        for (segment in 0 until segments) {
            val p0 = at(segment - 1); val p1 = at(segment); val p2 = at(segment + 1); val p3 = at(segment + 2)
            for (step in 0 until SPLINE_STEPS) {
                val t = step / SPLINE_STEPS.toFloat(); val t2 = t * t; val t3 = t2 * t
                fun c(a: Float, b: Float, c: Float, d: Float) = .5f * (2 * b + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3)
                out += ShapeVertex(c(p0.x, p1.x, p2.x, p3.x), c(p0.y, p1.y, p2.y, p3.y))
            }
        }
        if (!closed) out += points.last()
        return out
    }

    /**
     * CSP combines balloons on one balloon layer: the outlines of the other balloons of [balloon]'s
     * layer that overlap it, in [balloon]'s box pixels (page units), so its line can leave out their insides.
     */
    fun neighbours(page: InkPage, balloon: PageElement.Balloon): List<List<ShapeVertex>> {
        val mine = bounds(page, balloon)
        return page.elements.filterIsInstance<PageElement.Balloon>().filter { other ->
            other.id != balloon.id && other.layerId == balloon.layerId && other.deformation == null && bounds(page, other).let { b ->
                b[0] < mine[2] && b[2] > mine[0] && b[1] < mine[3] && b[3] > mine[1]
            }
        }.flatMap { other ->
            // A flash joins with the opening inside its lines, not its whole box.
            val shapes = other.flash?.let { listOf(flashOpening(other, it)) } ?: outlines(other, other.width, other.height)
            shapes.map { outline -> outline.map { toBox(balloon, onPage(other, it, page), page) } }
        }
    }

    /** [flash]'s inner ellipse, the opening its lines leave, in [balloon]'s box (page units). */
    fun flashOpening(balloon: PageElement.Balloon, flash: LayerGenerator.EffectLines): List<ShapeVertex> {
        val w = (flash.innerWidth * balloon.width).coerceAtLeast(1f); val h = (flash.innerHeight * balloon.height).coerceAtLeast(1f)
        val left = flash.centerX * balloon.width - w / 2f; val top = flash.centerY * balloon.height - h / 2f
        return body(BalloonShape.ELLIPSE, w, h).map { ShapeVertex(it.x + left, it.y + top) }
    }

    /** A point of [balloon]'s box (page units) on the page, after its rotation. */
    fun onPage(balloon: PageElement.Balloon, point: ShapeVertex, page: InkPage): ShapeVertex {
        val cx = balloon.x * page.width + balloon.width / 2f; val cy = balloon.y * page.height + balloon.height / 2f
        val a = Math.toRadians(balloon.rotationDegrees.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val dx = point.x - balloon.width / 2f; val dy = point.y - balloon.height / 2f
        return ShapeVertex(cx + dx * c - dy * s, cy + dx * s + dy * c)
    }

    /** A page point in [balloon]'s box (page units), before its rotation. */
    fun toBox(balloon: PageElement.Balloon, point: ShapeVertex, page: InkPage): ShapeVertex {
        val cx = balloon.x * page.width + balloon.width / 2f; val cy = balloon.y * page.height + balloon.height / 2f
        val a = Math.toRadians(balloon.rotationDegrees.toDouble()); val c = cos(a).toFloat(); val s = sin(a).toFloat()
        val dx = point.x - cx; val dy = point.y - cy
        return ShapeVertex(balloon.width / 2f + dx * c + dy * s, balloon.height / 2f - dx * s + dy * c)
    }

    /** Page bounds (left, top, right, bottom) of everything [balloon] draws. */
    fun bounds(page: InkPage, balloon: PageElement.Balloon): FloatArray {
        val points = outlines(balloon, balloon.width, balloon.height).flatten().map { onPage(balloon, it, page) }
        if (points.isEmpty()) return floatArrayOf(0f, 0f, 0f, 0f)
        return floatArrayOf(points.minOf { it.x }, points.minOf { it.y }, points.maxOf { it.x }, points.maxOf { it.y })
    }

    private fun quad(a: ShapeVertex, c: ShapeVertex, b: ShapeVertex): List<ShapeVertex> = (0..TAIL_STEPS).map { step ->
        val t = step / TAIL_STEPS.toFloat(); val u = 1f - t
        ShapeVertex(u * u * a.x + 2 * u * t * c.x + t * t * b.x, u * u * a.y + 2 * u * t * c.y + t * t * b.y)
    }

    /** Where [tail]'s tip is on the page, in page units, after the balloon's rotation. */
    fun tipOnPage(balloon: PageElement.Balloon, tail: BalloonTail, pageWidth: Float, pageHeight: Float): ShapeVertex {
        val cx = balloon.x * pageWidth + balloon.width / 2f
        val cy = balloon.y * pageHeight + balloon.height / 2f
        val dx = (tail.tipX - .5f) * balloon.width
        val dy = (tail.tipY - .5f) * balloon.height
        val angle = Math.toRadians(balloon.rotationDegrees.toDouble())
        val c = cos(angle).toFloat(); val s = sin(angle).toFloat()
        return ShapeVertex(cx + dx * c - dy * s, cy + dx * s + dy * c)
    }

    /** [tail] with its tip moved to the page point ([x], [y]) in page units. */
    fun tipFromPage(balloon: PageElement.Balloon, tail: BalloonTail, x: Float, y: Float, pageWidth: Float, pageHeight: Float): BalloonTail {
        val dx = x - (balloon.x * pageWidth + balloon.width / 2f)
        val dy = y - (balloon.y * pageHeight + balloon.height / 2f)
        val angle = Math.toRadians(balloon.rotationDegrees.toDouble())
        val c = cos(angle).toFloat(); val s = sin(angle).toFloat()
        return tail.copy(tipX = .5f + (dx * c + dy * s) / balloon.width.coerceAtLeast(1f),
            tipY = .5f + (-dx * s + dy * c) / balloon.height.coerceAtLeast(1f))
    }

    /** The rectangle inside the body that holds the balloon's text, as box fractions (left, top, width, height). */
    fun textArea(shape: BalloonShape): FloatArray {
        val share = when (shape) {
            BalloonShape.ELLIPSE -> (1.0 / sqrt(2.0)).toFloat()
            BalloonShape.ROUNDED, BalloonShape.RECTANGLE -> .84f
            BalloonShape.CLOUD -> .62f
            BalloonShape.FLASH -> .5f
            BalloonShape.CUSTOM -> .62f
        }
        return floatArrayOf((1f - share) / 2f, (1f - share) / 2f, share, share)
    }

    private const val SEGMENT_PIXELS = 4.0
    private const val CORNER_STEPS = 10
    private const val TAIL_STEPS = 16
    private const val SPLINE_STEPS = 12
    private const val ROUNDED_OVALS = 3
    private const val OVAL_STEPS = 24
}
