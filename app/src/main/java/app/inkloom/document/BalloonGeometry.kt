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
        val body = body(balloon.shape, width, height)
        val tails = balloon.tails.mapNotNull { tail(it, width, height) }
        return tails.fold(body) { outline, tail -> PolygonUnion.union(outline, tail) }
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
            BalloonShape.ELLIPSE -> oval(segments) { 1.0 }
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
        }
        return floatArrayOf((1f - share) / 2f, (1f - share) / 2f, share, share)
    }

    private const val SEGMENT_PIXELS = 4.0
    private const val CORNER_STEPS = 10
    private const val TAIL_STEPS = 16
}
