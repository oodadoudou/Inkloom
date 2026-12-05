package app.inkloom.document

import kotlin.math.hypot

/**
 * CSP's Preferences > Tool "Lower pen pressure at the start and end of lines when drawing with a
 * finger or mouse", kept in a vector line: the stored pressure rises from nothing at both ends to
 * the drawn pressure over [length] (page units), so the line re-renders tapered as it was drawn.
 */
object VectorFingerTaper {
    /** [points] (x, y, pressure triples) with their pressure tapered over [length] at each end. */
    fun apply(points: List<Float>, length: Float): List<Float> {
        val count = points.size / 3
        if (count < 2 || !(length > 0f)) return points
        val along = FloatArray(count)
        for (i in 1 until count) along[i] = along[i - 1] + hypot(points[i * 3] - points[i * 3 - 3], points[i * 3 + 1] - points[i * 3 - 2])
        val total = along[count - 1]
        return List(points.size) { index ->
            if (index % 3 != 2) points[index]
            else {
                val i = index / 3
                points[index] * (minOf(along[i], total - along[i]) / length).coerceIn(0f, 1f)
            }
        }
    }
}
