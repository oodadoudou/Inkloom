package app.inkloom.engine.v5.composite

import app.inkloom.document.ToneDotShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The figure dots (ellipse, star, heart, flower) as polar outlines, and the noise screen. A figure
 * of size s is the set of points within s/2 · g(θ) of its origin, so its area is (s/2)² · ½∫g².
 */
internal object ToneShapes {
    val FIGURES = setOf(ToneDotShape.ELLIPSE, ToneDotShape.STAR, ToneDotShape.HEART, ToneDotShape.FLOWER)

    /** Height of an ellipse dot against its width. */
    const val ELLIPSE_RATIO = .65f
    private const val STAR_INNER = .5f
    /** The heart outline (origin at its notch) spans about ±2.35 across; this centres it in the cell. */
    private const val HEART_SCALE = 2.35f
    private const val HEART_LIFT = .7f
    private const val HALF_PI = (PI / 2).toFloat()
    private const val TWO_PI = (PI * 2).toFloat()

    private val areas: Map<ToneDotShape, Float> = FIGURES.associateWith { shape ->
        val steps = 1440
        (0 until steps).sumOf { i -> profile(shape, TWO_PI * (i + .5f) / steps).let { (it * it).toDouble() } }.toFloat() * TWO_PI / steps / 2f
    }

    /** Area of the figure at size 2 (unit half-size). */
    fun area(shape: ToneDotShape): Float = areas.getValue(shape)

    /** Signed distance (cell units, negative inside) from the cell-centred point ([du], [dv]) to a figure of [size]. */
    fun edge(shape: ToneDotShape, du: Float, dv: Float, size: Float): Float {
        val half = size / 2f
        // Screen v runs down; the outlines are drawn with y up.
        val y = if (shape == ToneDotShape.HEART) -dv - HEART_LIFT * half else -dv
        val angle = atan2(y, du)
        return hypot(du, y) - half * profile(shape, angle)
    }

    /** The outline's radius in the direction [angle] (radians, y up), at unit half-size. */
    fun profile(shape: ToneDotShape, angle: Float): Float = when (shape) {
        ToneDotShape.ELLIPSE -> 1f / sqrt(cos(angle) * cos(angle) + sin(angle) * sin(angle) / (ELLIPSE_RATIO * ELLIPSE_RATIO))
        ToneDotShape.STAR -> star(angle - HALF_PI)
        ToneDotShape.HEART -> {
            val s = sin(angle)
            (2f - 2f * s + s * sqrt(abs(cos(angle))) / (s + 1.4f)) / HEART_SCALE
        }
        ToneDotShape.FLOWER -> .55f + .45f * abs(cos(2.5f * (angle - HALF_PI)))
        else -> 1f
    }

    /** A five-pointed star: straight edges between outer points (radius 1) and inner corners. */
    private fun star(fromPoint: Float): Float {
        val sector = TWO_PI / 5f
        var a = ((fromPoint % sector) + sector) % sector
        if (a > sector / 2f) a = sector - a
        val bx = STAR_INNER * cos(sector / 2f); val by = STAR_INNER * sin(sector / 2f)
        return by / (cos(a) * by - sin(a) * (bx - 1f))
    }

    /** Noise: grains of [size] pixels in world space, each inked when its seeded value is below [density]. */
    fun noise(x: Float, y: Float, density: Float, size: Float): Float {
        val grain = size.coerceIn(1f, 64f)
        return if (hash(floor(x / grain).toInt(), floor(y / grain).toInt()) < density) 1f else 0f
    }

    private fun hash(ix: Int, iy: Int): Float {
        var h = ix * 374761393 + iy * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h ushr 8) / 16777216f
    }
}
