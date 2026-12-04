package app.inkloom.ui

import app.inkloom.document.BalloonGeometry
import app.inkloom.document.ShapeVertex
import app.inkloom.settings.FrameCutShape
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * CSP's Cut border by polyline or spline: taps place the line's points, a second tap on the last
 * point finishes it. Points are view pixels.
 */
internal class FrameCutLine {
    val points = ArrayList<Pair<Float, Float>>()

    fun clear() = points.clear()

    /** A tap at ([x], [y]): the finished points when it lands on the last point again, else null. */
    fun tap(x: Float, y: Float, reach: Float): List<Pair<Float, Float>>? {
        val last = points.lastOrNull()
        if (last != null && hypot(x - last.first, y - last.second) <= reach) {
            return if (points.size >= 2) points.toList().also { points.clear() } else null
        }
        points += x to y
        return null
    }

    companion object {
        /** The dividing line [shape] draws through [points]: the points themselves, or a spline through them. */
        fun line(shape: FrameCutShape, points: List<Pair<Float, Float>>): List<Pair<Float, Float>> =
            if (shape != FrameCutShape.SPLINE || points.size < 3) points
            else BalloonGeometry.spline(points.map { ShapeVertex(it.first, it.second) }, closed = false).map { it.x to it.y }

        /** Snap angle: ([x], [y]) turned about ([ax], [ay]) to the nearest [stepDegrees]; null turns freely. */
        fun stepped(ax: Float, ay: Float, x: Float, y: Float, stepDegrees: Float?): Pair<Float, Float> {
            if (stepDegrees == null || stepDegrees <= 0f) return x to y
            val length = hypot(x - ax, y - ay)
            val step = Math.toRadians(stepDegrees.toDouble())
            val angle = (atan2((y - ay).toDouble(), (x - ax).toDouble()) / step).roundToInt() * step
            return (ax + cos(angle) * length).toFloat() to (ay + sin(angle) * length).toFloat()
        }
    }
}
