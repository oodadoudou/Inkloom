package app.inkloom.engine.v5.composite

import app.inkloom.document.ToneDotShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Amplitude-modulated halftone dots. A screen of [pitch]-pixel cells rotated by the screen angle
 * (given as its cosine and sine) is sampled in world pixels, so tiles join without seams. Noise
 * is a seeded grain in world space instead of a screen.
 */
object PixelTone {
    /** Size of the dot, in cell units, that covers [density] of its cell. */
    fun dotSize(dot: ToneDotShape, density: Float): Float = when (dot) {
        ToneDotShape.CIRCLE -> sqrt(density / PI.toFloat()) * 2f
        ToneDotShape.SQUARE -> sqrt(density)
        // An L1 dot of radius a covers 2a² of its cell, or 1 − 2(1 − a)² once neighbours merge.
        ToneDotShape.DIAMOND -> sqrt(2f) * if (density <= .5f) sqrt(density / 2f) else 1f - sqrt((1f - density) / 2f)
        ToneDotShape.LINE -> density
        ToneDotShape.CROSS -> 1f - sqrt(1f - density)
        ToneDotShape.ELLIPSE, ToneDotShape.STAR, ToneDotShape.HEART, ToneDotShape.FLOWER ->
            sqrt(density / ToneShapes.area(dot)) * 2f
        ToneDotShape.NOISE -> density
    }

    /**
     * Dot coverage 0..1 at world point ([x], [y]) for a cell covered to [density], with a one-pixel
     * soft edge. [offsetX] and [offsetY] move the dots within their cells (cell units); [noiseSize]
     * is the grain of the noise screen in pixels.
     */
    fun coverage(x: Float, y: Float, density: Float, pitch: Float, cos: Float, sin: Float, dot: ToneDotShape,
                 offsetX: Float = 0f, offsetY: Float = 0f, noiseSize: Float = 1f): Float {
        if (density >= 1f) return 1f
        if (density <= 0f) return 0f
        if (dot == ToneDotShape.NOISE) return ToneShapes.noise(x, y, density, noiseSize)
        val u = (x * cos + y * sin) / pitch - offsetX
        val v = (-x * sin + y * cos) / pitch - offsetY
        // Figure dots past half the cell are drawn as the paper showing through between them.
        if (dot in ToneShapes.FIGURES && density > .5f) return 1f - figureCoverage(u + .5f, v + .5f, 1f - density, pitch, dot)
        return figureCoverage(u, v, density, pitch, dot)
    }

    private fun figureCoverage(u: Float, v: Float, density: Float, pitch: Float, dot: ToneDotShape): Float {
        val size = dotSize(dot, density)
        val fu = u - floor(u) - .5f
        val fv = v - floor(v) - .5f
        // Signed distance to the nearest dot edge, in cell units (negative inside). Large round and
        // diamond dots reach into neighbouring cells and merge, as on a real screen.
        fun edge(du: Float, dv: Float) = when (dot) {
            ToneDotShape.CIRCLE -> hypot(du, dv) - size / 2f
            ToneDotShape.SQUARE -> max(abs(du), abs(dv)) - size / 2f
            ToneDotShape.DIAMOND -> (abs(du) + abs(dv)) / sqrt(2f) - size / 2f
            ToneDotShape.LINE -> abs(dv) - size / 2f
            ToneDotShape.CROSS -> min(abs(du), abs(dv)) - size / 2f
            else -> ToneShapes.edge(dot, du, dv, size)
        }
        var distance = edge(fu, fv)
        if (dot == ToneDotShape.CIRCLE || dot == ToneDotShape.DIAMOND || dot in ToneShapes.FIGURES)
            for (nu in -1..1) for (nv in -1..1) if (nu != 0 || nv != 0) distance = min(distance, edge(fu - nu, fv - nv))
        return (.5f - distance * pitch).coerceIn(0f, 1f)
    }
}
