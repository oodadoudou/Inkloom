package app.inkloom.document

import kotlin.math.PI

/** One copy made by the symmetry ruler: a turn about the centre, or a mirror across a line through it. */
sealed interface SymmetryCopy {
    data class Turn(val radians: Float) : SymmetryCopy
    data class Mirror(val axisRadians: Float) : SymmetryCopy
}

/**
 * CSP's symmetry ruler. [rays] leave the centre at even angles from the guide angle. Turned only,
 * a stroke repeats once per ray. With line symmetry every ray is a mirror line, which for an even
 * count gives one copy per ray and for an odd count twice as many.
 */
object SymmetryLines {
    const val MIN = 2
    const val MAX = 32

    fun clamp(lines: Int) = lines.coerceIn(MIN, MAX)

    fun copies(lines: Int, rotationOnly: Boolean, baseRadians: Float): List<SymmetryCopy> {
        val count = clamp(lines)
        if (rotationOnly) return List(count) { SymmetryCopy.Turn((2.0 * PI * it / count).toFloat()) }
        val order = if (count % 2 == 0) count / 2 else count
        return List(order) { SymmetryCopy.Turn((2.0 * PI * it / order).toFloat()) } +
            List(order) { SymmetryCopy.Mirror(baseRadians + (PI * it / order).toFloat()) }
    }

    /** Directions of the guide rays drawn from the centre. */
    fun rays(lines: Int, baseRadians: Float): List<Float> {
        val count = clamp(lines)
        return List(count) { baseRadians + (2.0 * PI * it / count).toFloat() }
    }
}

/** ([x], [y]) through [transform], the same map a mirrored stroke sample takes. */
fun app.inkloom.engine.v5.raster.PaintSampleTransform.map(x: Float, y: Float): Pair<Float, Float> = (a * x + c * y + tx) to (b * x + d * y + ty)

/** [points] (x, y pairs) through [transform]; a mirror reverses the winding, which a fill does not mind. */
fun app.inkloom.engine.v5.raster.PaintSampleTransform.map(points: FloatArray): FloatArray =
    FloatArray(points.size).also { out ->
        for (i in 0 until points.size / 2) {
            val (x, y) = map(points[i * 2], points[i * 2 + 1])
            out[i * 2] = x; out[i * 2 + 1] = y
        }
    }
