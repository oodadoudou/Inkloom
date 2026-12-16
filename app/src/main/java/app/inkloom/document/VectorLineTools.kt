package app.inkloom.document

import kotlin.math.hypot

/**
 * The line layer's own tools that follow the reference app: Change width and Change colour retouch
 * whole lines the pen passes over, Pressure drags the width at one control point, and placed curves
 * and polylines keep the points they were placed by as their control points. Positions are frame pixels.
 */
object VectorLineTools {
    /** Pressure: a drag this many pixels to the right adds 100% to the control point's width; to the left it takes 100% away. */
    const val PRESSURE_PIXELS_PER_FULL = 200f
    /** Pressure runs from 0% to 200% of the width the control point had when the pen touched it. */
    const val MAXIMUM_PRESSURE = 2f

    /** Change width: every line the path touches within [reach] takes the pen's width [diameter] (pixels), its pressure kept. */
    fun changeWidth(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float, diameter: Float): VectorLayerContent {
        val units = (diameter / frame.pixelsPerUnit).coerceAtLeast(.01f)
        return retouched(content, frame, path, reach) { stroke -> if (stroke.diameter == units) stroke else stroke.copy(diameter = units) }
    }

    /** Change colour: every line the path touches within [reach] takes [colorArgb]. */
    fun changeColor(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float, colorArgb: Int): VectorLayerContent =
        retouched(content, frame, path, reach) { stroke -> if (stroke.colorArgb == colorArgb) stroke else stroke.copy(colorArgb = colorArgb) }

    /**
     * Pressure: the width at the control point nearest the path's start changes with how far the pen
     * moves right (thicker) or left (thinner), from 0% to 200%, easing out to the control points beside
     * it. Started on a line between control points, a control point is added there first.
     */
    fun pressure(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float): VectorLayerContent {
        if (path.count == 0) return content
        val x = path.x(0); val y = path.y(0)
        val ratio = pressureRatio(path.x(path.count - 1) - x)
        if (ratio == 1f) return content
        val start = if (VectorLineShape.nearestControlPoint(content, frame, x, y, reach) != null) content
            else VectorControlPoints.add(content, frame, x, y, reach)
        val (strokeIndex, point) = VectorLineShape.nearestControlPoint(start, frame, x, y, reach) ?: return content
        val stroke = start.strokes[strokeIndex]
        val line = PixelLine(stroke, frame)
        val controls = VectorLineShape.controlPoints(stroke, frame)
        val at = controls.indexOf(point)
        if (at < 0) return start
        val widths = FloatArray(line.count) { i -> line.width[i] * (1f + (ratio - 1f) * VectorControlPoints.falloff(line, controls, at, i)) }
        if (widths.max() <= 0f) return start
        // Preserve zero-pressure tips outside the edit, and allow a drag all the way to zero.
        val edited = VectorWidths.withWidths(line, widths, minimumFraction = 0f)
        return start.copy(strokes = start.strokes.mapIndexed { i, it -> if (i == strokeIndex) edited else it })
    }

    /** The Pressure tool's width at the control point, as a share of where it started, for a drag of [dx] pixels. */
    fun pressureRatio(dx: Float): Float = (1f + dx / PRESSURE_PIXELS_PER_FULL).coerceIn(0f, MAXIMUM_PRESSURE)

    /**
     * [stroke] drawn along [outline] keeps the figure's placed points [anchors] (x, y pairs, the same
     * pixels as the outline, in order) as its control points: smooth for a curve, corners for a polyline.
     * The two ends are always control points.
     */
    fun withAnchors(stroke: VectorStroke, outline: FloatArray, anchors: FloatArray, corners: Boolean): VectorStroke {
        val count = outline.size / 2
        if (count < 2 || anchors.size < 6) return stroke
        val arc = FloatArray(count)
        for (i in 1 until count) arc[i] = arc[i - 1] + hypot(outline[i * 2] - outline[i * 2 - 2], outline[i * 2 + 1] - outline[i * 2 - 1])
        val total = arc[count - 1]
        if (total <= 1e-6f) return stroke
        val fractions = ArrayList<Float>()
        var from = 0
        for (a in 1 until anchors.size / 2 - 1) {
            val ax = anchors[a * 2]; val ay = anchors[a * 2 + 1]
            // The outline passes through each placed point in turn: the first one it meets from the last found.
            var best = from; var bestDistance = Float.MAX_VALUE
            for (i in from until count) {
                val d = hypot(outline[i * 2] - ax, outline[i * 2 + 1] - ay)
                if (d < bestDistance) { bestDistance = d; best = i }
                if (d <= ON_POINT) break
            }
            from = best
            val fraction = arc[best] / total
            if (fraction > 0f && fraction < 1f && fractions.lastOrNull() != fraction) fractions += fraction
        }
        if (fractions.isEmpty()) return stroke
        return stroke.copy(controls = fractions, corners = if (corners) fractions.toList() else null)
    }

    private const val ON_POINT = .5f

    private inline fun retouched(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float,
                                 edit: (VectorStroke) -> VectorStroke): VectorLayerContent {
        var changed = false
        val strokes = content.strokes.map { stroke ->
            if (!path.touches(PixelLine(stroke, frame), reach)) stroke else edit(stroke).also { if (it !== stroke) changed = true }
        }
        return if (changed) content.copy(strokes = strokes) else content
    }
}
