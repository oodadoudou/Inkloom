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
    /** CSP's Justify and Position in frame. */
    val justify: TextJustify = TextJustify.NONE,
    val framePosition: TextFramePosition = TextFramePosition.START,
    /** CSP's Ruby settings, the shifts in output pixels. */
    val rubyScale: Float = TextLayoutEngine.RUBY_SCALE,
    val rubyAlignment: RubyAlignment = RubyAlignment.CENTER,
    val rubyShift: Float = 0f,
    val rubyLift: Float = 0f,
    val rubyFont: String? = null,
    /** CSP's Ruby word space, as a share of the ruby size. */
    val rubySpace: Float = 0f,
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
        val rubyLane = if (spec.ruby.isNotEmpty()) size * spec.rubyScale else 0f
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
        val offset = framed(spec, across, extent)
        val runs = kept.flatMapIndexed { index, (hardLine, line, pieces) ->
            val ruby = spec.ruby.filter { it.line == hardLine }
            val last = kept.getOrNull(index + 1)?.first != hardLine
            if (spec.vertical) column(spec, measure, line, pieces, ruby, index, spec.boxWidth - offset - rubyLane - size / 2f - index * pitch, last)
            else row(spec, measure, line, pieces, ruby, index, offset + rubyLane + size + index * pitch, last)
        }
        return TextLayout(runs, kept.size, extent)
    }

    private fun row(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>,
                    ruby: List<LineRuby>, index: Int, baseline: Float, last: Boolean): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val start = visible.first().start
        val text = line.substring(start, visible.last().end)
        val width = measure.width(text, spec.size)
        val alignment = TextJustification.alignment(spec, last)
        val x = when (alignment) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxWidth - width) / 2f
            InkTextAlignment.END -> spec.boxWidth - width
        }
        val spread = TextJustification.spread(spec, last, text, spec.boxWidth - width)
        fun xAt(i: Int) = x + measure.width(line.substring(start, i), spec.size) + spread.extraBefore(i - start)
        val rubySize = spec.size * spec.rubyScale
        val furigana = ruby.filter { it.start >= start && it.end <= visible.last().end && it.end > it.start }.flatMap { mark ->
            RubyPlacement.row(mark.text, xAt(mark.start), xAt(mark.end), baseline - spec.size * RUBY_RISE - spec.rubyLift, rubySize, spec, measure, index)
        }
        val base = if (spread.none) listOf(PlacedRun(text, x, baseline, spec.size, lineIndex = index))
            else TextJustification.letters(text).map { (offset, letter) -> PlacedRun(letter, xAt(start + offset), baseline, spec.size, lineIndex = index) }
        return base + furigana
    }

    /** Where the lines start across the frame, as Position in frame (or a balloon's centring) says. */
    private fun framed(spec: TextLayoutSpec, across: Float, extent: Float): Float = when {
        spec.centered || spec.framePosition == TextFramePosition.CENTER -> (across - extent) / 2f
        spec.framePosition == TextFramePosition.END -> across - extent
        else -> 0f
    }

    private fun column(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>,
                       ruby: List<LineRuby>, index: Int, center: Float, last: Boolean): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val length = visible.sumOf { it.advance.toDouble() }.toFloat()
        val gap = TextJustification.spread(spec, last, " ".repeat(visible.size), spec.boxHeight - length).let { if (it.none) 0f else it.gap }
        var y = when (TextJustification.alignment(spec, last)) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxHeight - length) / 2f
            InkTextAlignment.END -> spec.boxHeight - length
        }
        val tops = HashMap<Int, Float>()
        val runs = mutableListOf<PlacedRun>()
        visible.forEach { piece ->
            tops[piece.start] = y
            if (piece.kind != PieceKind.SPACE) runs += cell(line.substring(piece.start, piece.end), piece.kind, center, y, spec.size, measure, index)
            y += piece.advance + gap
        }
        val bottoms = visible.associate { it.end to (tops.getValue(it.start) + it.advance) }
        return runs + rubyColumn(spec, measure, ruby, tops, bottoms, center + spec.size / 2f, index)
    }

    /** Ruby beside a column: each mark's letters along its base letters from [tops] to [bottoms], right of [edge]. */
    private fun rubyColumn(spec: TextLayoutSpec, measure: TextMeasure, ruby: List<LineRuby>, tops: Map<Int, Float>, bottoms: Map<Int, Float>,
                           edge: Float, index: Int): List<PlacedRun> {
        val rubySize = spec.size * spec.rubyScale
        val runs = mutableListOf<PlacedRun>()
        ruby.forEach { mark ->
            val top = tops[mark.start] ?: return@forEach
            val bottom = bottoms[mark.end] ?: return@forEach
            val characters = mark.text.codePoints().toArray().map { String(Character.toChars(it)) }
            val rubyStep = RubyPlacement.step(spec.rubyAlignment, bottom - top, characters.size, rubySize) + spec.rubySpace * rubySize
            var rubyY = RubyPlacement.start(spec.rubyAlignment, top, bottom, characters.size, rubySize, rubyStep, spec.rubySpace * rubySize) + spec.rubyShift
            characters.forEach { character ->
                val kind = when (VerticalGlyphs.form(character.codePointAt(0))) {
                    VerticalForm.UPRIGHT -> PieceKind.UPRIGHT
                    VerticalForm.CORNER -> PieceKind.CORNER
                    VerticalForm.SMALL -> PieceKind.SMALL
                    VerticalForm.SIDEWAYS -> PieceKind.SIDEWAYS
                }
                runs += cell(character, kind, edge + rubySize / 2f + spec.rubyLift, rubyY, rubySize, measure, index).copy(ruby = true, font = spec.rubyFont)
                rubyY += rubyStep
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
     * size, colour and font. Lines wrap where the letters in their own sizes reach the edge.
     */
    private fun styled(spec: TextLayoutSpec, measure: TextMeasure): TextLayout {
        val size = spec.size.coerceAtLeast(.01f)
        val rubyLane = if (spec.ruby.isNotEmpty()) size * spec.rubyScale else 0f
        val limit = if (spec.wrap) (if (spec.vertical) spec.boxHeight else spec.boxWidth) else null
        fun styleAt(hardLine: Int, index: Int) = spec.styles.lastOrNull { it.line == hardLine && index >= it.start && index < it.end }
        fun sizeAt(hardLine: Int, index: Int) = styleAt(hardLine, index)?.size?.let { it * size / spec.size.coerceAtLeast(.01f) }?.takeIf { it > 0f } ?: size
        val laid = spec.lines.flatMapIndexed { lineIndex, line ->
            val ranges = spec.ruby.filter { it.line == lineIndex }.map { it.start until it.end }
            val pieces = TextLineBreaker.pieces(line, spec.vertical, size, spec.letterSpacing, measure, spec.tateChuYoko)
            // Lines break where the letters really end: each in its own size, with its Manual kerning.
            val sized = pieces.map { piece ->
                val at = sizeAt(lineIndex, piece.start)
                piece.copy(advance = piece.advance * at / size + kerning(styleAt(lineIndex, piece.start), at) * line.codePointCount(piece.start, piece.end))
            }
            val original = pieces.associateBy { it.start }
            TextLineBreaker.breakLines(line, sized, limit, ranges, size, measure).map { broken -> Triple(lineIndex, line, broken.map { original.getValue(it.start) }) }
        }
        val tallest = laid.map { (hardLine, _, pieces) -> pieces.filter { it.kind != PieceKind.SPACE }.flatMap { it.start until it.end }.maxOfOrNull { sizeAt(hardLine, it) } ?: size }
        val across = if (spec.vertical) spec.boxWidth else spec.boxHeight
        // Lines (or columns) step by their own largest letters.
        val starts = tallest.runningFold(0f) { at, tall -> at + tall * spec.lineSpacing + rubyLane }
        val kept = laid.indices.filter { !spec.clip || it == 0 || starts[it] + rubyLane + tallest[it] <= across }.let { fit -> laid.take(fit.size) }
        val extent = if (kept.isEmpty()) 0f else starts[kept.lastIndex] + rubyLane + tallest[kept.lastIndex] * (1f + DESCENT)
        val offset = framed(spec, across, extent)
        val runs = kept.flatMapIndexed { index, (hardLine, line, pieces) ->
            val last = kept.getOrNull(index + 1)?.first != hardLine
            if (spec.vertical) styledColumn(spec, measure, line, pieces, spec.ruby.filter { it.line == hardLine }, index,
                spec.boxWidth - offset - rubyLane - tallest[index] / 2f - starts[index], tallest[index], last,
                { styleAt(hardLine, it) }, { sizeAt(hardLine, it) })
            else styledRow(spec, measure, line, pieces, spec.ruby.filter { it.line == hardLine }, index,
                offset + rubyLane + tallest[index] + starts[index], last, { styleAt(hardLine, it) }, { sizeAt(hardLine, it) })
        }
        return TextLayout(runs, kept.size, extent)
    }

    private fun styledRow(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>, ruby: List<LineRuby>, index: Int,
                          baseline: Float, last: Boolean, styleAt: (Int) -> LineStyle?, sizeAt: (Int) -> Float): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val start = visible.first().start; val end = visible.last().end
        // Runs of one style; each measured in its own size and font, with its Manual kerning after each letter.
        val cuts = (listOf(start, end) + (start until end).filter { it > start && styleAt(it) != styleAt(it - 1) }).distinct().sorted()
        val segments = cuts.zipWithNext().map { (a, b) -> Triple(a, b, styleAt(a)) }
        fun advance(a: Int, b: Int, style: LineStyle?, until: Int): Float {
            val to = minOf(b, until)
            if (to <= a) return 0f
            val part = line.substring(a, to)
            return measure.width(part, sizeAt(a), style?.fontFamily) + kerning(style, sizeAt(a)) * part.codePointCount(0, part.length)
        }
        val lastLetter = line.offsetByCodePoints(end, -1)
        val width = segments.sumOf { (a, b, style) -> advance(a, b, style, b).toDouble() }.toFloat() - kerning(styleAt(lastLetter), sizeAt(lastLetter))
        val left = when (TextJustification.alignment(spec, last)) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxWidth - width) / 2f
            InkTextAlignment.END -> spec.boxWidth - width
        }
        val spread = TextJustification.spread(spec, last, line.substring(start, end), spec.boxWidth - width)
        fun xAt(i: Int): Float = left + segments.sumOf { (a, b, style) -> advance(a, b, style, i).toDouble() }.toFloat() + spread.extraBefore(i - start)
        val runs = segments.flatMap { (a, b, style) ->
            fun run(value: String, at: Int) = PlacedRun(value, xAt(at), baseline, sizeAt(a), lineIndex = index, colorArgb = style?.colorArgb, font = style?.fontFamily)
            if (spread.none && kerning(style, 1f) == 0f) listOf(run(line.substring(a, b), a))
            else TextJustification.letters(line.substring(a, b)).map { (offset, letter) -> run(letter, a + offset) }
        }
        val rubySize = spec.size * spec.rubyScale
        val furigana = ruby.filter { it.start >= start && it.end <= end && it.end > it.start }.flatMap { mark ->
            RubyPlacement.row(mark.text, xAt(mark.start), xAt(mark.end), baseline - sizeAt(mark.start) * RUBY_RISE - spec.rubyLift, rubySize, spec, measure, index)
        }
        return runs + furigana
    }

    private fun styledColumn(spec: TextLayoutSpec, measure: TextMeasure, line: String, pieces: List<TextPiece>, ruby: List<LineRuby>, index: Int,
                             center: Float, tallest: Float, last: Boolean, styleAt: (Int) -> LineStyle?, sizeAt: (Int) -> Float): List<PlacedRun> {
        val visible = pieces.dropLastWhile { it.kind == PieceKind.SPACE }
        if (visible.isEmpty()) return emptyList()
        val base = spec.size.coerceAtLeast(.01f)
        fun advance(piece: TextPiece) = piece.advance * sizeAt(piece.start) / base + kerning(styleAt(piece.start), sizeAt(piece.start))
        val length = visible.sumOf { advance(it).toDouble() }.toFloat() - kerning(styleAt(visible.last().start), sizeAt(visible.last().start))
        val gap = TextJustification.spread(spec, last, " ".repeat(visible.size), spec.boxHeight - length).let { if (it.none) 0f else it.gap }
        var y = when (TextJustification.alignment(spec, last)) {
            InkTextAlignment.START -> 0f
            InkTextAlignment.CENTER -> (spec.boxHeight - length) / 2f
            InkTextAlignment.END -> spec.boxHeight - length
        }
        val runs = mutableListOf<PlacedRun>()
        val tops = HashMap<Int, Float>(); val bottoms = HashMap<Int, Float>()
        visible.forEach { piece ->
            val style = styleAt(piece.start)
            tops[piece.start] = y
            if (piece.kind != PieceKind.SPACE) runs += cell(line.substring(piece.start, piece.end), piece.kind, center, y, sizeAt(piece.start), measure, index)
                .copy(colorArgb = style?.colorArgb, font = style?.fontFamily)
            bottoms[piece.end] = y + advance(piece)
            y += advance(piece) + gap
        }
        // Ruby stays beside the column, right of its largest letters.
        return runs + rubyColumn(spec, measure, ruby, tops, bottoms, center + tallest / 2f, index)
    }

    /** CSP's Manual kerning after one letter of [style] in letters [size] tall. */
    private fun kerning(style: LineStyle?, size: Float): Float = (style?.kern?.takeIf(Float::isFinite) ?: 0f) * size

    /** Below the last baseline, as a share of the text size. */
    private const val DESCENT = .25f
    /** Ruby baseline above the base baseline, as a share of the base size. */
    const val RUBY_RISE = .95f
    private const val CORNER_SHIFT = .5f
    private const val SMALL_SHIFT = .1f
}
