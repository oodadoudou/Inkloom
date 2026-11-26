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
