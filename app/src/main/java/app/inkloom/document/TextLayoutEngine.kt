package app.inkloom.document

/** Ruby [text] over characters [start] until [end] of hard line [line]. */
data class LineRuby(val line: Int, val start: Int, val end: Int, val text: String)

/** Everything the layout needs, in output pixels. */
data class TextLayoutSpec(
    val lines: List<String>,
    val ruby: List<LineRuby> = emptyList(),
    val size: Float,
    val lineSpacing: Float = 1.2f,
    val letterSpacing: Float = 0f,
    val boxWidth: Float,
    val boxHeight: Float,
    val alignment: InkTextAlignment = InkTextAlignment.START,
    val wrap: Boolean = false,
    val vertical: Boolean = false,
    /** Drops lines (or columns) that start past the box, as text always has. */
    val clip: Boolean = true,
    val centered: Boolean = false,
    /** Glyph width and height scale (CSP's horizontal and vertical ratio). */
    val horizontalRatio: Float = 1f,
    val verticalRatio: Float = 1f,
    /** Auto TateChuYoko: half-width runs up to this many letters stand across a vertical column; 0 is none. */
    val tateChuYoko: Int = VerticalGlyphs.DEFAULT_ACROSS,
    /** CSP's style per character on display lines; empty lays the text out in one style. */
    val styles: List<LineStyle> = emptyList(),
)

/**
 * One draw call: [text] with its baseline start at ([x], [y]), turned 90° clockwise about that point
 * when [sideways]. [ruby] runs are furigana; [lineIndex] is the laid-out line or column.
 */
data class PlacedRun(val text: String, val x: Float, val y: Float, val size: Float, val sideways: Boolean = false,
                     val ruby: Boolean = false, val lineIndex: Int = 0,
                     /** Drawn scaled by these about ([x], [y]), before any sideways turn. */
                     val scaleX: Float = 1f, val scaleY: Float = 1f,
                     /** A styled run's own colour and font; null keeps the text object's. */
                     val colorArgb: Long? = null, val font: String? = null)

/** Placed runs and the extent of the lines across the line direction (height, or width when vertical). */
data class TextLayout(val runs: List<PlacedRun>, val lineCount: Int, val extent: Float)

/** Lays out text objects in box coordinates; one implementation for the canvas and every export. */
object TextLayoutEngine {
    const val RUBY_SCALE = .5f

    fun layout(spec: TextLayoutSpec, measure: TextMeasure): TextLayout {
        val h = spec.horizontalRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        val v = spec.verticalRatio.takeIf { it.isFinite() && it > 0f } ?: 1f
        if (h == 1f && v == 1f) return unscaled(spec, measure)
        // Laid out in a box squeezed by the ratios, then the whole result stretched back: glyphs, pitch and spacing scale together.
        val inner = unscaled(spec.copy(boxWidth = spec.boxWidth / h, boxHeight = spec.boxHeight / v, horizontalRatio = 1f, verticalRatio = 1f), measure)
        return TextLayout(inner.runs.map { it.copy(x = it.x * h, y = it.y * v, scaleX = h, scaleY = v) }, inner.lineCount,
            inner.extent * if (spec.vertical) h else v)
    }

    private fun unscaled(spec: TextLayoutSpec, measure: TextMeasure): TextLayout {
        val size = spec.size.coerceAtLeast(.01f)
        val rubyLane = if (spec.ruby.isNotEmpty()) size * RUBY_SCALE else 0f
        val pitch = size * spec.lineSpacing + rubyLane
        val limit = if (spec.wrap) (if (spec.vertical) spec.boxHeight else spec.boxWidth) else null
        if (spec.styles.isNotEmpty()) return styled(spec, measure)
        val laid = spec.lines.flatMapIndexed { lineIndex, line ->
            val ranges = spec.ruby.filter { it.line == lineIndex }.map { it.start until it.end }
            val pieces = TextLineBreaker.pieces(line, spec.vertical, size, spec.letterSpacing, measure, spec.tateChuYoko)
            TextLineBreaker.breakLines(line, pieces, limit, ranges, size, measure).map { Triple(lineIndex, line, it) }
        }
        val across = if (spec.vertical) spec.boxWidth else spec.boxHeight
        val maxLines = if (spec.clip) ((across - rubyLane) / (size * spec.lineSpacing + rubyLane)).toInt().coerceAtLeast(1) else Int.MAX_VALUE
        val kept = laid.take(maxLines)
        val extent = if (kept.isEmpty()) 0f else rubyLane + size + (kept.size - 1) * pitch + size * DESCENT
        val offset = if (spec.centered) (across - extent) / 2f else 0f
        val runs = kept.flatMapIndexed { index, (hardLine, line, pieces) ->
            val ruby = spec.ruby.filter { it.line == hardLine }
            if (spec.vertical) column(spec, measure, line, pieces, ruby, index, spec.boxWidth - offset - rubyLane - size / 2f - index * pitch)
            else row(spec, measure, line, pieces, ruby, index, offset + rubyLane + size + index * pitch)
        }
        return TextLayout(runs, kept.size, extent)
    }

    private fun row(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>,
                    ruby: List<LineRuby>, index: Int, baseline: Float): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val start = visible.first().start
        val text = line.substring(start, visible.last().end)
        val width = measure.width(text, spec.size)
        val x = when (spec.alignment) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxWidth - width) / 2f
            InkTextAlignment.END -> spec.boxWidth - width
        }
        val rubySize = spec.size * RUBY_SCALE
        val furigana = ruby.filter { it.start >= start && it.end <= visible.last().end && it.end > it.start }.map { mark ->
            val left = x + measure.width(line.substring(start, mark.start), spec.size)
            val right = x + measure.width(line.substring(start, mark.end), spec.size)
            val rubyWidth = measure.width(mark.text, rubySize)
            PlacedRun(mark.text, (left + right - rubyWidth) / 2f, baseline - spec.size * RUBY_RISE, rubySize, ruby = true, lineIndex = index)
        }
        return listOf(PlacedRun(text, x, baseline, spec.size, lineIndex = index)) + furigana
    }

    private fun column(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>,
                       ruby: List<LineRuby>, index: Int, center: Float): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val length = visible.sumOf { it.advance.toDouble() }.toFloat()
        var y = when (spec.alignment) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxHeight - length) / 2f
            InkTextAlignment.END -> spec.boxHeight - length
        }
        val tops = HashMap<Int, Float>()
        val runs = mutableListOf<PlacedRun>()
        visible.forEach { piece ->
            tops[piece.start] = y
            if (piece.kind != PieceKind.SPACE) runs += cell(line.substring(piece.start, piece.end), piece.kind, center, y, spec.size, measure, index)
            y += piece.advance
        }
        val rubySize = spec.size * RUBY_SCALE
        val bottoms = visible.associate { it.end to (tops.getValue(it.start) + it.advance) }
        ruby.forEach { mark ->
            val top = tops[mark.start] ?: return@forEach
            val bottom = bottoms[mark.end] ?: return@forEach
            val characters = mark.text.codePoints().toArray().map { String(Character.toChars(it)) }
            var rubyY = (top + bottom) / 2f - characters.size * rubySize / 2f
            characters.forEach { character ->
                val kind = when (VerticalGlyphs.form(character.codePointAt(0))) {
                    VerticalForm.UPRIGHT -> PieceKind.UPRIGHT
                    VerticalForm.CORNER -> PieceKind.CORNER
                    VerticalForm.SMALL -> PieceKind.SMALL
                    VerticalForm.SIDEWAYS -> PieceKind.SIDEWAYS
                }
                runs += cell(character, kind, center + spec.size / 2f + rubySize / 2f, rubyY, rubySize, measure, index).copy(ruby = true)
                rubyY += rubySize
            }
        }
        return runs
    }

    /** One vertical cell or sideways run whose top is [top] on the column centred at [center]. */
    private fun cell(text: String, kind: PieceKind, center: Float, top: Float, size: Float,
                     measure: TextMeasure, index: Int): PlacedRun = when (kind) {
        PieceKind.WORD, PieceKind.SIDEWAYS, PieceKind.SPACE ->
            PlacedRun(text, center - measure.middle(size), top, size, sideways = true, lineIndex = index)
        PieceKind.ACROSS -> {
            val width = measure.width(text, size)
            val fitted = if (width > size * .95f) size * size * .95f / width else size
            PlacedRun(text, center - measure.width(text, fitted) / 2f, top + size / 2f + measure.middle(fitted), fitted, lineIndex = index)
        }
        else -> {
            val shift = when (kind) { PieceKind.CORNER -> CORNER_SHIFT; PieceKind.SMALL -> SMALL_SHIFT; else -> 0f } * size
            PlacedRun(text, center - measure.width(text, size) / 2f + shift, top + size / 2f + measure.middle(size) - shift, size, lineIndex = index)
        }
    }

    /**
     * Text with CSP's style per character: each line as tall as its largest letters; each run in its own
     * size, colour and font. Line breaks fall where the text object's own size puts them.
     */
    private fun styled(spec: TextLayoutSpec, measure: TextMeasure): TextLayout {
        val size = spec.size.coerceAtLeast(.01f)
        val rubyLane = if (spec.ruby.isNotEmpty()) size * RUBY_SCALE else 0f
        val limit = if (spec.wrap) (if (spec.vertical) spec.boxHeight else spec.boxWidth) else null
        val laid = spec.lines.flatMapIndexed { lineIndex, line ->
            val ranges = spec.ruby.filter { it.line == lineIndex }.map { it.start until it.end }
            val pieces = TextLineBreaker.pieces(line, spec.vertical, size, spec.letterSpacing, measure, spec.tateChuYoko)
            TextLineBreaker.breakLines(line, pieces, limit, ranges, size, measure).map { Triple(lineIndex, line, it) }
        }
        fun styleAt(hardLine: Int, index: Int) = spec.styles.lastOrNull { it.line == hardLine && index >= it.start && index < it.end }
        fun sizeAt(hardLine: Int, index: Int) = styleAt(hardLine, index)?.size?.let { it * size / spec.size.coerceAtLeast(.01f) }?.takeIf { it > 0f } ?: size
        val tallest = laid.map { (hardLine, _, pieces) -> pieces.filter { it.kind != PieceKind.SPACE }.flatMap { it.start until it.end }.maxOfOrNull { sizeAt(hardLine, it) } ?: size }
        val across = if (spec.vertical) spec.boxWidth else spec.boxHeight
        // Lines (or columns) step by their own largest letters.
        val starts = tallest.runningFold(0f) { at, tall -> at + tall * spec.lineSpacing + rubyLane }
        val kept = laid.indices.filter { !spec.clip || it == 0 || starts[it] + rubyLane + tallest[it] <= across }.let { fit -> laid.take(fit.size) }
        val extent = if (kept.isEmpty()) 0f else starts[kept.lastIndex] + rubyLane + tallest[kept.lastIndex] * (1f + DESCENT)
        val offset = if (spec.centered) (across - extent) / 2f else 0f
        val runs = kept.flatMapIndexed { index, (hardLine, line, pieces) ->
            if (spec.vertical) styledColumn(spec, measure, line, pieces, index, spec.boxWidth - offset - rubyLane - tallest[index] / 2f - starts[index],
                { styleAt(hardLine, it) }, { sizeAt(hardLine, it) })
            else styledRow(spec, measure, line, pieces, spec.ruby.filter { it.line == hardLine }, index,
                offset + rubyLane + tallest[index] + starts[index], { styleAt(hardLine, it) }, { sizeAt(hardLine, it) })
        }
        return TextLayout(runs, kept.size, extent)
    }

    private fun styledRow(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>, ruby: List<LineRuby>, index: Int,
                          baseline: Float, styleAt: (Int) -> LineStyle?, sizeAt: (Int) -> Float): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val start = visible.first().start; val end = visible.last().end
        // Runs of one style; each measured in its own size and font.
        val cuts = (listOf(start, end) + (start until end).filter { it > start && styleAt(it) != styleAt(it - 1) }).distinct().sorted()
        val segments = cuts.zipWithNext().map { (a, b) -> Triple(a, b, styleAt(a)) }
        val widths = segments.map { (a, b, style) -> measure.width(line.substring(a, b), sizeAt(a), style?.fontFamily) }
        val width = widths.sum()
        var x = when (spec.alignment) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxWidth - width) / 2f
            InkTextAlignment.END -> spec.boxWidth - width
        }
        val left = x
        fun xAt(i: Int): Float = left + segments.indices.sumOf { k ->
            val (a, b, style) = segments[k]
            if (i <= a) 0.0 else measure.width(line.substring(a, minOf(b, i)), sizeAt(a), style?.fontFamily).toDouble()
        }.toFloat()
        val runs = segments.mapIndexed { k, (a, b, style) ->
            PlacedRun(line.substring(a, b), x, baseline, sizeAt(a), lineIndex = index, colorArgb = style?.colorArgb, font = style?.fontFamily).also { x += widths[k] }
        }
        val rubySize = spec.size * RUBY_SCALE
        val furigana = ruby.filter { it.start >= start && it.end <= end && it.end > it.start }.map { mark ->
            val rubyWidth = measure.width(mark.text, rubySize)
            PlacedRun(mark.text, (xAt(mark.start) + xAt(mark.end) - rubyWidth) / 2f, baseline - sizeAt(mark.start) * RUBY_RISE, rubySize, ruby = true, lineIndex = index)
        }
        return runs + furigana
    }

    private fun styledColumn(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>, index: Int, center: Float,
                             styleAt: (Int) -> LineStyle?, sizeAt: (Int) -> Float): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val base = spec.size.coerceAtLeast(.01f)
        fun advance(piece: TextPiece) = piece.advance * sizeAt(piece.start) / base
        val length = visible.sumOf { advance(it).toDouble() }.toFloat()
        var y = when (spec.alignment) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxHeight - length) / 2f
            InkTextAlignment.END -> spec.boxHeight - length
        }
        val runs = mutableListOf<PlacedRun>()
        visible.forEach { piece ->
            val style = styleAt(piece.start)
            if (piece.kind != PieceKind.SPACE) runs += cell(line.substring(piece.start, piece.end), piece.kind, center, y, sizeAt(piece.start), measure, index)
                .copy(colorArgb = style?.colorArgb, font = style?.fontFamily)
            y += advance(piece)
        }
        return runs
    }

    /** Below the last baseline, as a share of the text size. */
    private const val DESCENT = .25f
    /** Ruby baseline above the base baseline, as a share of the base size. */
    const val RUBY_RISE = .95f
    private const val CORNER_SHIFT = .5f
    private const val SMALL_SHIFT = .1f
}
