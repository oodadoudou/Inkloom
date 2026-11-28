package app.inkloom.document

/** A vector line's opacity along its length ([VectorStroke.opacityStops]). */
object VectorLineOpacity {
    /** The opacity at [fraction] of the line's length from [stops] (fraction, opacity pairs); 1 without stops. */
    fun at(stops: List<Float>?, fraction: Float): Float {
        if (stops.isNullOrEmpty() || stops.size < 2) return 1f
        val pairs = stops.chunked(2).filter { it.size == 2 }.sortedBy { it[0] }
        if (fraction <= pairs.first()[0]) return pairs.first()[1].coerceIn(0f, 1f)
        if (fraction >= pairs.last()[0]) return pairs.last()[1].coerceIn(0f, 1f)
        val index = pairs.indexOfFirst { it[0] >= fraction }
        val (f0, o0) = pairs[index - 1].let { it[0] to it[1] }
        val (f1, o1) = pairs[index].let { it[0] to it[1] }
        val t = if (f1 - f0 <= 1e-6f) 1f else (fraction - f0) / (f1 - f0)
        return (o0 + (o1 - o0) * t).coerceIn(0f, 1f)
    }

    /** The stops of the part of a line from [from] to [to] (fractions of the whole), as fractions of that part. */
    fun part(stops: List<Float>?, from: Float, to: Float): List<Float>? {
        if (stops.isNullOrEmpty() || stops.size < 2 || to - from <= 1e-6f) return stops?.takeIf { it.size >= 2 }
        val inside = stops.chunked(2).filter { it.size == 2 && it[0] > from && it[0] < to }.map { it[0] to it[1] }
        return (listOf(from to at(stops, from)) + inside + listOf(to to at(stops, to)))
            .flatMap { (f, o) -> listOf((f - from) / (to - from), o) }
    }

    /** Each point's opacity factor along [stroke] in [frame], or null when the line is opaque all along. */
    fun perPoint(stroke: VectorStroke, frame: VectorFrame): FloatArray? {
        val stops = stroke.opacityStops?.takeIf { it.size >= 2 } ?: return null
        val line = PixelLine(stroke, frame)
        val total = line.arc[line.count - 1]
        return FloatArray(line.count) { i -> at(stops, if (total <= 1e-6f) 0f else line.arc[i] / total) }
    }
}
