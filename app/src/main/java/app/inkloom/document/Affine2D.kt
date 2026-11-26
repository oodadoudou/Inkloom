package app.inkloom.document

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** A 2D affine map: x' = a·x + c·y + e, y' = b·x + d·y + f (y down, angles clockwise on screen). */
data class Affine2D(val a: Float = 1f, val b: Float = 0f, val c: Float = 0f, val d: Float = 1f, val e: Float = 0f, val f: Float = 0f) {
    fun mapX(x: Float, y: Float): Float = a * x + c * y + e
    fun mapY(x: Float, y: Float): Float = b * x + d * y + f

    /** This map after [other]: [other] applies first. */
    operator fun times(other: Affine2D): Affine2D = Affine2D(
        a * other.a + c * other.b, b * other.a + d * other.b,
        a * other.c + c * other.d, b * other.c + d * other.d,
        a * other.e + c * other.f + e, b * other.e + d * other.f + f)

    /** The map back, or null when it flattens the plane. */
    fun inverted(): Affine2D? {
        val det = a * d - b * c
        if (abs(det) < 1e-9f || !det.isFinite()) return null
        return Affine2D(d / det, -b / det, -c / det, a / det, (c * f - d * e) / det, (b * e - a * f) / det)
    }

    val isIdentity: Boolean get() = abs(a - 1f) < 1e-6f && abs(b) < 1e-6f && abs(c) < 1e-6f && abs(d - 1f) < 1e-6f && abs(e) < 1e-4f && abs(f) < 1e-4f

    companion object {
        val IDENTITY = Affine2D()
        fun translate(x: Float, y: Float) = Affine2D(e = x, f = y)
        fun scale(s: Float) = Affine2D(a = s, d = s)
        fun rotate(degrees: Float): Affine2D {
            val r = Math.toRadians(degrees.toDouble())
            val cs = cos(r).toFloat(); val sn = sin(r).toFloat()
            return Affine2D(cs, sn, -sn, cs)
        }
    }
}
