package app.inkloom.document

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.tan

/**
 * A spherical (equidistant) lens around a centre, in page pixels. Screen points are the lens image;
 * their straight-perspective positions follow r = f·tan(r′ / f), so straight lines through a
 * vanishing point show as arcs that bend more the further they are from the centre.
 */
class FisheyeLens(private val centerX: Float, private val centerY: Float, strength: Float, width: Float, height: Float) {
    private val focal: Float = hypot(width, height) / 2f / (strength.coerceIn(MIN_STRENGTH, 1f) * MAX_ANGLE)

    /** Where the edge of the lens image is: everything at infinity lies on this circle. */
    val horizonRadius: Float get() = focal * HALF_PI

    /** Screen pixels to straight-perspective pixels. */
    fun undistort(x: Float, y: Float): Pair<Float, Float> {
        val dx = x - centerX; val dy = y - centerY
        val r = hypot(dx, dy)
        if (r < 1e-4f) return x to y
        val angle = (r / focal).coerceAtMost(HALF_PI * EDGE)
        val scale = focal * tan(angle) / r
        return centerX + dx * scale to centerY + dy * scale
    }

    /** Straight-perspective pixels to screen pixels. */
    fun distort(x: Float, y: Float): Pair<Float, Float> {
        val dx = x - centerX; val dy = y - centerY
        val r = hypot(dx, dy)
        if (r < 1e-4f) return x to y
        val scale = focal * atan(r / focal) / r
        return centerX + dx * scale to centerY + dy * scale
    }

    /**
     * The screen image of the straight line from [fromX], [fromY] towards [towardX], [towardY]
     * (both screen pixels), sampled densely enough to draw as a smooth arc out to the lens edge.
     */
    fun ray(fromX: Float, fromY: Float, towardX: Float, towardY: Float, samples: Int = RAY_SAMPLES): FloatArray {
        val (ax, ay) = undistort(fromX, fromY)
        val (bx, by) = undistort(towardX, towardY)
        return rayAlong(fromX, fromY, bx - ax, by - ay, samples)
    }

    /** As [ray], with the direction ([directionX], [directionY]) given behind the lens. */
    fun rayAlong(fromX: Float, fromY: Float, directionX: Float, directionY: Float, samples: Int = RAY_SAMPLES): FloatArray {
        val (ax, ay) = undistort(fromX, fromY)
        val length = hypot(directionX, directionY).coerceAtLeast(1e-6f)
        val ux = directionX / length; val uy = directionY / length
        val out = FloatArray(samples * 2)
        for (k in 0 until samples) {
            // Evenly spaced in viewing angle, so far parts of the line are not wasted samples.
            val t = focal * tan(k.toFloat() / (samples - 1) * HALF_PI * EDGE)
            val (x, y) = distort(ax + ux * t, ay + uy * t)
            out[k * 2] = x; out[k * 2 + 1] = y
        }
        return out
    }

    companion object {
        /** The viewing half-angle, in radians, the page corner reaches at full distortion. */
        const val MAX_ANGLE = 1.4f
        private const val MIN_STRENGTH = .01f
        private const val HALF_PI = (PI / 2).toFloat()
        private const val EDGE = .995f
        const val RAY_SAMPLES = 48

        /** The lens of a fisheye perspective ruler on a page of [width] × [height] pixels. */
        fun of(ruler: PerspectiveRuler, width: Float, height: Float): FisheyeLens =
            FisheyeLens(ruler.centerX * width, ruler.centerY * height, ruler.fisheye, width, height)
    }
}

/** A stroke held to one curved guide: the pen is projected onto the straight line behind the lens. */
class FisheyeSnapConstraint internal constructor(
    private val lens: FisheyeLens,
    private val startX: Float,
    private val startY: Float,
    private val directionX: Float,
    private val directionY: Float,
    private val pageWidth: Float,
    private val pageHeight: Float,
) : PerspectiveConstraint {
    override fun apply(x: Float, y: Float): RulerGuidePoint {
        val (ux, uy) = lens.undistort(x * pageWidth, y * pageHeight)
        val amount = (ux - startX) * directionX + (uy - startY) * directionY
        val (sx, sy) = lens.distort(startX + directionX * amount, startY + directionY * amount)
        return RulerGuidePoint((sx / pageWidth).coerceIn(0f, 1f), (sy / pageHeight).coerceIn(0f, 1f))
    }
}

object FisheyePerspective {
    /**
     * Locks the stroke to the guide whose direction, behind the lens, best matches the pen's first
     * meaningful movement: towards a snapping vanishing point, or level / upright where 1- and
     * 2-point perspective have them. Coordinates are page fractions.
     */
    fun constraintAt(
        ruler: PerspectiveRuler,
        startX: Float, startY: Float,
        movementX: Float, movementY: Float,
        pageWidth: Float, pageHeight: Float,
        minimumMovementPixels: Float = 3f,
    ): FisheyeSnapConstraint? {
        if (ruler.fisheye <= 0f || pageWidth <= 0f || pageHeight <= 0f) return null
        val snapping = (0 until ruler.count).filter { ruler.snap[it] }
        if (snapping.isEmpty()) return null
        val screenMove = hypot((movementX - startX) * pageWidth, (movementY - startY) * pageHeight)
        if (!screenMove.isFinite() || screenMove < minimumMovementPixels.coerceAtLeast(0f)) return null
        val lens = FisheyeLens.of(ruler, pageWidth, pageHeight)
        val (sx, sy) = lens.undistort(startX * pageWidth, startY * pageHeight)
        val (mx, my) = lens.undistort(movementX * pageWidth, movementY * pageHeight)
        val moveX = mx - sx; val moveY = my - sy
        val moveLength = hypot(moveX, moveY)
        if (moveLength < 1e-4f) return null
        val candidates = buildList {
            snapping.forEach { index ->
                val (vx, vy) = lens.undistort(ruler.x(index) * pageWidth, ruler.y(index) * pageHeight)
                add(vx - sx to vy - sy)
            }
            when (ruler.count) { 1 -> { add(1f to 0f); add(0f to 1f) }; 2 -> add(0f to 1f) }
        }.filter { (x, y) -> hypot(x, y) > 1e-4f }
        val (dx, dy) = candidates.maxByOrNull { (x, y) -> abs(moveX * x + moveY * y) / (moveLength * hypot(x, y)) } ?: return null
        val length = hypot(dx, dy)
        return FisheyeSnapConstraint(lens, sx, sy, dx / length, dy / length, pageWidth, pageHeight)
    }
}
