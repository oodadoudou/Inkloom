package app.inkloom.document

/**
 * What "brush" means for a vector line: the round pen's settings, which also give the line's
 * width profile, and the [brush] it keeps (null draws with the round pen).
 */
data class VectorPenStyle(val opacity: Float, val minimumPressureScale: Float, val hardness: Float, val brush: VectorStrokeBrush? = null) {
    init { require(opacity in 0f..1f && minimumPressureScale in 0f..1f && hardness in 0f..1f) { "Pen settings are out of range" } }

    /** [stroke] drawn with this style; a line that already had a brush keeps its seed. */
    fun applied(stroke: VectorStroke): VectorStroke = stroke.copy(opacity = opacity, minimumPressureScale = minimumPressureScale, hardness = hardness,
        brush = brush?.forLine(stroke.id, stroke.brush?.seed))

    companion object {
        fun of(stroke: VectorStroke) = VectorPenStyle(stroke.opacity, stroke.minimumPressureScale, stroke.hardness, stroke.brush)
    }
}

/**
 * CSP's Object tool on a vector layer: tapping picks one line, which can then be recoloured,
 * re-widthed, given the current brush or deleted. Positions are frame pixels.
 */
object VectorLinePick {
    /**
     * Id of the line whose drawn width passes within [slop] pixels of (px, py); the line whose
     * edge is nearest wins, the upper line on a tie. Null when no line is that close.
     */
    fun hit(content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, slop: Float): String? {
        var best: String? = null; var bestGap = Float.MAX_VALUE
        for (index in content.strokes.indices.reversed()) {
            val stroke = content.strokes[index]
            val line = PixelLine(stroke, frame)
            val reach = line.width.max() * .5f + slop
            if (!line.boundsNear(px, py, reach)) continue
            val spot = line.nearestSpot(px, py)
            val gap = spot.distance - spot.radius
            if (gap <= slop && gap < bestGap) { bestGap = gap; best = stroke.id }
        }
        return best
    }

    /** [ids] with [id] added, or only [id] when not [adding]; tapping a picked line while adding drops it. */
    fun toggled(ids: Set<String>, id: String?, adding: Boolean): Set<String> = when {
        id == null -> if (adding) ids else emptySet()
        !adding -> setOf(id)
        id in ids -> ids - id
        else -> ids + id
    }

    /** The picked lines' common full-pressure width in page units, or null when they differ or none is picked. */
    fun width(content: VectorLayerContent, ids: Set<String>): Float? =
        content.strokes.filter { it.id in ids }.map { it.diameter }.distinct().singleOrNull()

    fun recolored(content: VectorLayerContent, ids: Set<String>, colorArgb: Int) = edited(content, ids) { it.copy(colorArgb = colorArgb) }

    fun resized(content: VectorLayerContent, ids: Set<String>, diameter: Float) =
        edited(content, ids) { it.copy(diameter = diameter.coerceIn(MINIMUM_DIAMETER, MAXIMUM_DIAMETER)) }

    fun restyled(content: VectorLayerContent, ids: Set<String>, style: VectorPenStyle) = edited(content, ids, style::applied)

    fun deleted(content: VectorLayerContent, ids: Set<String>) =
        if (content.strokes.none { it.id in ids }) content else content.copy(strokes = content.strokes.filterNot { it.id in ids })

    fun opaque(content: VectorLayerContent, ids: Set<String>, opacity: Float) = edited(content, ids) { it.copy(opacity = opacity.coerceIn(0f, 1f)) }

    /** The picked lines' common opacity, or null when they differ or none is picked. */
    fun opacity(content: VectorLayerContent, ids: Set<String>): Float? =
        content.strokes.filter { it.id in ids }.map { it.opacity }.distinct().singleOrNull()

    /** Ids of the lines with any part inside the pixel rectangle [left], [top], [right], [bottom]. */
    fun inRectangle(content: VectorLayerContent, frame: VectorFrame, left: Float, top: Float, right: Float, bottom: Float): Set<String> {
        val l = minOf(left, right); val r = maxOf(left, right); val t = minOf(top, bottom); val b = maxOf(top, bottom)
        fun inside(x: Float, y: Float) = x in l..r && y in t..b
        return content.strokes.filterTo(linkedSetOf()) { stroke ->
            val line = PixelLine(stroke, frame)
            (0 until line.count).any { inside(line.x[it], line.y[it]) } || (0 until line.count - 1).any { i ->
                val edges = listOf(floatArrayOf(l, t, r, t), floatArrayOf(r, t, r, b), floatArrayOf(r, b, l, b), floatArrayOf(l, b, l, t))
                edges.any { e -> VectorEditMath.crossing(line.x[i], line.y[i], line.x[i + 1], line.y[i + 1], e[0], e[1], e[2], e[3]) != null }
            }
        }.mapTo(linkedSetOf()) { it.id }
    }

    /** The lines [ids] moved by ([dx], [dy]) pixels. */
    fun translated(content: VectorLayerContent, frame: VectorFrame, ids: Set<String>, dx: Float, dy: Float): VectorLayerContent =
        if (dx == 0f && dy == 0f) content else edited(content, ids) { stroke ->
            stroke.copy(points = (0 until stroke.pointCount).flatMap { i ->
                listOf(frame.pageX(frame.pixelX(stroke.x(i)) + dx), frame.pageY(frame.pixelY(stroke.y(i)) + dy), stroke.pressure(i))
            })
        }

    /** A control point of the lines [ids] dragged along [path], as Correct line's Control point moves it. */
    fun movedPoint(content: VectorLayerContent, frame: VectorFrame, ids: Set<String>, path: VectorGesturePath, reach: Float): VectorLayerContent {
        val picked = VectorLayerContent(content.strokes.filter { it.id in ids })
        val moved = VectorLineShape.moveControlPoint(picked, frame, path, reach)
        if (moved === picked) return content
        val byId = moved.strokes.associateBy { it.id }
        return content.copy(strokes = content.strokes.map { byId[it.id] ?: it })
    }

    /** Control point positions (pixel x, y pairs) of the picked lines, for handles. */
    fun handles(content: VectorLayerContent, frame: VectorFrame, ids: Set<String>): List<Pair<Float, Float>> =
        content.strokes.filter { it.id in ids }.flatMap { stroke ->
            VectorLineShape.controlPoints(stroke, frame).map { frame.pixelX(stroke.x(it)) to frame.pixelY(stroke.y(it)) }
        }

    /** Lines unchanged by [edit] stay the same objects, so only changed lines are re-rendered. */
    private fun edited(content: VectorLayerContent, ids: Set<String>, edit: (VectorStroke) -> VectorStroke): VectorLayerContent {
        val strokes = content.strokes.map { stroke -> if (stroke.id in ids) edit(stroke).takeUnless { it == stroke } ?: stroke else stroke }
        return if (strokes.indices.all { strokes[it] === content.strokes[it] }) content else content.copy(strokes = strokes)
    }

    private const val MINIMUM_DIAMETER = .01f
    private const val MAXIMUM_DIAMETER = 2000f
}
