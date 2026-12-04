package app.inkloom.document

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** An SVG transform: x' = a·x + c·y + e, y' = b·x + d·y + f. */
internal data class SvgMatrix(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float) {
    /** This transform applied after [other]: points go through [other] first. */
    operator fun times(other: SvgMatrix) = SvgMatrix(
        a * other.a + c * other.b, b * other.a + d * other.b,
        a * other.c + c * other.d, b * other.c + d * other.d,
        a * other.e + c * other.f + e, b * other.e + d * other.f + f)

    fun apply(point: Pair<Float, Float>): Pair<Float, Float> =
        (a * point.first + c * point.second + e) to (b * point.first + d * point.second + f)

    /** How much the transform scales a line's width: the square root of its area scale. */
    val scale: Float get() = sqrt(abs(a * d - b * c)).takeIf { it.isFinite() && it > 0f } ?: 1f

    companion object {
        val IDENTITY = SvgMatrix(1f, 0f, 0f, 1f, 0f, 0f)
        private val functionPattern = Regex("(matrix|translate|scale|rotate|skewX|skewY)\\s*\\(([^)]*)\\)", RegexOption.IGNORE_CASE)
        private val numberPattern = Regex("[-+]?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?")

        /** A `transform` attribute: its functions applied right to left, as SVG does. */
        fun parse(text: String?): SvgMatrix {
            if (text.isNullOrBlank()) return IDENTITY
            return functionPattern.findAll(text).fold(IDENTITY) { total, match ->
                val n = numberPattern.findAll(match.groupValues[2]).mapNotNull { it.value.toFloatOrNull() }.toList()
                total * when (match.groupValues[1].lowercase()) {
                    "matrix" -> if (n.size >= 6) SvgMatrix(n[0], n[1], n[2], n[3], n[4], n[5]) else IDENTITY
                    "translate" -> SvgMatrix(1f, 0f, 0f, 1f, n.getOrElse(0) { 0f }, n.getOrElse(1) { 0f })
                    "scale" -> n.getOrElse(0) { 1f }.let { sx -> SvgMatrix(sx, 0f, 0f, n.getOrElse(1) { sx }, 0f, 0f) }
                    "rotate" -> {
                        val angle = n.getOrElse(0) { 0f } * PI.toFloat() / 180f
                        val turn = SvgMatrix(cos(angle), sin(angle), -sin(angle), cos(angle), 0f, 0f)
                        if (n.size >= 3) SvgMatrix(1f, 0f, 0f, 1f, n[1], n[2]) * turn * SvgMatrix(1f, 0f, 0f, 1f, -n[1], -n[2]) else turn
                    }
                    "skewx" -> SvgMatrix(1f, 0f, tan(n.getOrElse(0) { 0f } * PI.toFloat() / 180f), 1f, 0f, 0f)
                    else -> SvgMatrix(1f, tan(n.getOrElse(0) { 0f } * PI.toFloat() / 180f), 0f, 1f, 0f, 0f)
                }
            }
        }
    }
}

/** SVG's elliptical arc (path command A) as points, by the specification's endpoint-to-centre conversion. */
internal object SvgArc {
    fun points(x1: Float, y1: Float, rxIn: Float, ryIn: Float, rotationDegrees: Float, large: Boolean, sweep: Boolean,
               x2: Float, y2: Float): List<Pair<Float, Float>> {
        var rx = abs(rxIn).toDouble(); var ry = abs(ryIn).toDouble()
        if (rx == 0.0 || ry == 0.0 || (x1 == x2 && y1 == y2)) return listOf(x2 to y2)
        val phi = rotationDegrees * PI / 180.0; val cosPhi = cos(phi); val sinPhi = sin(phi)
        val dx = (x1 - x2) / 2.0; val dy = (y1 - y2) / 2.0
        val x1p = cosPhi * dx + sinPhi * dy; val y1p = -sinPhi * dx + cosPhi * dy
        // Radii too small to reach are scaled up, as the specification says.
        val lambda = x1p * x1p / (rx * rx) + y1p * y1p / (ry * ry)
        if (lambda > 1) { rx *= sqrt(lambda); ry *= sqrt(lambda) }
        val numerator = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p
        val denominator = rx * rx * y1p * y1p + ry * ry * x1p * x1p
        val factor = (if (large == sweep) -1 else 1) * sqrt((numerator / denominator).coerceAtLeast(0.0))
        val cxp = factor * rx * y1p / ry; val cyp = -factor * ry * x1p / rx
        val cx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0; val cy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0
        fun angle(ux: Double, uy: Double, vx: Double, vy: Double): Double = atan2(ux * vy - uy * vx, ux * vx + uy * vy)
        val start = angle(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
        var delta = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
        if (!sweep && delta > 0) delta -= 2 * PI else if (sweep && delta < 0) delta += 2 * PI
        val steps = ceil(abs(delta) / (PI / 16)).toInt().coerceIn(2, 64)
        return (1..steps).map { i ->
            val t = start + delta * i / steps
            val px = rx * cos(t); val py = ry * sin(t)
            if (i == steps) x2 to y2 else (cosPhi * px - sinPhi * py + cx).toFloat() to (sinPhi * px + cosPhi * py + cy).toFloat()
        }
    }
}
