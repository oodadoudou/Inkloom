package app.inkloom.document

import org.junit.Assert.assertEquals

/** A 200 × 100 pixel frame, 2 pixels per page unit, and helpers in its pixels. */
internal object VectorEditFixtures {
    val frame = VectorFrame(200, 100, pixelsPerUnit = 2f)

    /** A line through pixel points given as x, y pairs. */
    fun line(vararg xy: Float, pressure: Float = 1f, diameter: Float = 2f, id: String = java.util.UUID.randomUUID().toString()) =
        VectorStroke(id = id, points = (xy.indices step 2).flatMap { listOf(xy[it] / frame.width, xy[it + 1] / frame.height, pressure) },
            colorArgb = 0xFF000000.toInt(), diameter = diameter, minimumPressureScale = 0f)

    /** A straight line from (x0, y0) to (x1, y1) with a point every [step] pixels. */
    fun dense(x0: Float, y0: Float, x1: Float, y1: Float, step: Float = 5f, diameter: Float = 2f, id: String = java.util.UUID.randomUUID().toString()): VectorStroke {
        val n = maxOf(1, (kotlin.math.hypot(x1 - x0, y1 - y0) / step).toInt())
        return line(*FloatArray((n + 1) * 2) { k -> val i = k / 2; val t = i.toFloat() / n; if (k % 2 == 0) x0 + (x1 - x0) * t else y0 + (y1 - y0) * t },
            diameter = diameter, id = id)
    }

    /** A gesture through pixel points at full pressure. */
    fun path(vararg xy: Float, pressure: Float = 1f) = VectorGesturePath((xy.indices step 2).flatMap { listOf(xy[it], xy[it + 1], pressure) })

    fun px(stroke: VectorStroke, i: Int) = frame.pixelX(stroke.x(i))
    fun py(stroke: VectorStroke, i: Int) = frame.pixelY(stroke.y(i))
    fun pixels(stroke: VectorStroke) = (0 until stroke.pointCount).map { px(stroke, it) to py(stroke, it) }

    /** Full width in pixels at point [i]. */
    fun width(stroke: VectorStroke, i: Int) = frame.radius(stroke, stroke.pressure(i)) * 2f

    fun assertNear(expected: Float, actual: Float, tolerance: Float = .05f, message: String = "") = assertEquals(message, expected, actual, tolerance)
}
