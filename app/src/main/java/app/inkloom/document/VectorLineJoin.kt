package app.inkloom.document

import kotlin.math.hypot

/** Correct line edits that splice vector lines: connect two line ends, or redraw part of a line. */
object VectorLineJoin {
    private class End(val stroke: Int, val first: Boolean, val x: Float, val y: Float)

    /**
     * Joins the two closest ends of different lines that [path] passes within [reach] pixels of,
     * when they are at most [maxGap] pixels apart. Without [different], lines of another colour or
     * brush are not joined (CSP's VectorConnectDifferent). The joined line keeps the lower line's
     * place, id and style; widths carry over from both.
     */
    fun connect(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float,
                maxGap: Float = Float.MAX_VALUE, different: Boolean = true): VectorLayerContent {
        val ends = content.strokes.flatMapIndexed { index, stroke ->
            val line = PixelLine(stroke, frame)
            listOf(End(index, true, line.x[0], line.y[0]), End(index, false, line.x[line.count - 1], line.y[line.count - 1]))
                .filter { path.distance(it.x, it.y) <= reach }
        }
        var pair: Pair<End, End>? = null; var gap = Float.MAX_VALUE
        for (a in ends) for (b in ends) {
            if (a.stroke >= b.stroke) continue
            if (!different && !sameLook(content.strokes[a.stroke], content.strokes[b.stroke])) continue
            val d = hypot(a.x - b.x, a.y - b.y)
            if (d <= maxGap && d < gap) { gap = d; pair = a to b }
        }
        val (a, b) = pair ?: return content
        val lower = PixelLine(content.strokes[a.stroke], frame)
        val upper = PixelLine(content.strokes[b.stroke], frame)
        // The lower line runs into its joined end; the upper line runs out of its joined end.
        val head = if (a.first) (lower.count - 1 downTo 0).toList() else (0 until lower.count).toList()
        var tail = if (b.first) (0 until upper.count).toList() else (upper.count - 1 downTo 0).toList()
        if (gap < .5f && tail.size > 1) tail = tail.drop(1)
        val joined = joined(lower, head, upper, tail)
        return content.copy(strokes = content.strokes.mapIndexedNotNull { index, stroke ->
            when (index) { a.stroke -> joined; b.stroke -> null; else -> stroke }
        })
    }

    private fun sameLook(a: VectorStroke, b: VectorStroke) = a.colorArgb == b.colorArgb && a.brush?.presetId == b.brush?.presetId

    private fun joined(lower: PixelLine, head: List<Int>, upper: PixelLine, tail: List<Int>): VectorStroke {
        val a = lower.stroke; val b = upper.stroke
        val sameWidths = a.diameter == b.diameter && a.minimumPressureScale == b.minimumPressureScale
        val points = head.flatMap { listOf(a.x(it), a.y(it), a.pressure(it)) } + tail.flatMap { listOf(b.x(it), b.y(it), b.pressure(it)) }
        val stroke = a.copy(points = points)
        if (sameWidths) return stroke
        val widths = (head.map { lower.width[it] } + tail.map { upper.width[it] }).toFloatArray()
        return VectorWidths.withWidths(PixelLine(stroke, lower.frame), widths)
    }

    /**
     * Redraws the line nearest the start of [path] along [path]. When the path ends near the same
     * line, the part between the two spots is replaced; otherwise the line is redrawn from the
     * start spot to the end it heads for. The new part keeps the line's widths.
     */
    fun redraw(content: VectorLayerContent, frame: VectorFrame, path: VectorGesturePath, reach: Float): VectorLayerContent {
        if (path.count < 2) return content
        val sx = path.x(0); val sy = path.y(0); val ex = path.x(path.count - 1); val ey = path.y(path.count - 1)
        val target = content.strokes.indices.map { it to PixelLine(content.strokes[it], frame) }
            .filter { (_, line) -> line.count >= 2 }
            .map { (index, line) -> Triple(index, line, line.distance(sx, sy)) }
            .filter { it.third <= reach }
            .minByOrNull { it.third } ?: return content
        val (index, line) = target
        val stroke = line.stroke
        val s = line.nearestIndex(sx, sy)
        val e = line.nearestIndex(ex, ey)
        fun kept(range: IntRange) = range.flatMap { listOf(stroke.x(it), stroke.y(it), stroke.pressure(it)) }
        fun drawn(forward: Boolean, from: Float, to: Float): List<Float> {
            val order = (0 until path.count).toList().let { if (forward) it else it.reversed() }
            val along = FloatArray(order.size)
            for (k in 1 until order.size) along[k] = along[k - 1] +
                hypot(path.x(order[k]) - path.x(order[k - 1]), path.y(order[k]) - path.y(order[k - 1]))
            val total = along.last()
            return order.flatMapIndexed { k, i ->
                val t = if (total <= 1e-6f) 0f else along[k] / total
                listOf(frame.pageX(path.x(i)), frame.pageY(path.y(i)), from + (to - from) * t)
            }
        }
        val points = if (line.distance(ex, ey) <= reach && e != s) {
            val low = minOf(s, e); val high = maxOf(s, e)
            kept(0 until low) + drawn(s < e, stroke.pressure(low), stroke.pressure(high)) + kept(high + 1 until line.count)
        } else {
            val towardsLast = if (e != s) e > s else
                hypot(ex - line.x[line.count - 1], ey - line.y[line.count - 1]) <= hypot(ex - line.x[0], ey - line.y[0])
            val pressure = stroke.pressure(s)
            if (towardsLast) kept(0 until s) + drawn(true, pressure, pressure)
            else drawn(false, pressure, pressure) + kept(s + 1 until line.count)
        }
        val redrawn = stroke.copy(points = points)
        return content.copy(strokes = content.strokes.mapIndexed { i, it -> if (i == index) redrawn else it })
    }
}
