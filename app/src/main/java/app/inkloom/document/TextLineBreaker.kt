package app.inkloom.document

/** Glyph widths and the glyph middle for one font at any size: Paint on device, fixed values in tests. */
interface TextMeasure {
    fun width(text: String, size: Float): Float

    /** [text]'s width at [size] in [font] (a `system:` / `font:` reference); without fonts, as [width]. */
    fun width(text: String, size: Float, font: String?): Float = width(text, size)

    /** Distance from the baseline up to the middle of an ideograph. */
    fun middle(size: Float): Float
}

enum class PieceKind {
    /** Horizontal: a run of non-ideographic letters; vertical: the same run turned sideways. */
    WORD,
    SPACE,
    /** Horizontal: one ideograph or kana. */
    IDEOGRAPH,
    UPRIGHT,
    CORNER,
    SMALL,
    /** One sideways bracket or dash in vertical text. */
    SIDEWAYS,
    /** Tate-chu-yoko: a short half-width run set across the column. */
    ACROSS,
}

/** One unbreakable piece of a hard line: characters [start] until [end]. */
data class TextPiece(val start: Int, val end: Int, val kind: PieceKind, val advance: Float)

/** Splits lines into pieces and breaks them to a width, keeping ruby bases whole and following kinsoku. */
object TextLineBreaker {
    fun pieces(line: String, vertical: Boolean, size: Float, letterSpacing: Float, measure: TextMeasure,
               tateChuYoko: Int = VerticalGlyphs.DEFAULT_ACROSS): List<TextPiece> {
        val result = mutableListOf<TextPiece>()
        val cell = size * (1f + letterSpacing)
        var index = 0
        fun add(start: Int, end: Int, kind: PieceKind) {
            val advance = when (kind) {
                PieceKind.UPRIGHT, PieceKind.CORNER, PieceKind.SMALL, PieceKind.ACROSS -> cell
                else -> measure.width(line.substring(start, end), size)
            }
            result += TextPiece(start, end, kind, advance)
        }
        while (index < line.length) {
            val cp = line.codePointAt(index)
            val next = index + Character.charCount(cp)
            when {
                cp == ' '.code || cp == '\t'.code -> {
                    var end = next
                    while (end < line.length && (line[end] == ' ' || line[end] == '\t')) end++
                    add(index, end, PieceKind.SPACE); index = end
                }
                VerticalGlyphs.isIdeographic(cp) -> {
                    add(index, next, if (!vertical) PieceKind.IDEOGRAPH else when (VerticalGlyphs.form(cp)) {
                        VerticalForm.UPRIGHT -> PieceKind.UPRIGHT
                        VerticalForm.CORNER -> PieceKind.CORNER
                        VerticalForm.SMALL -> PieceKind.SMALL
                        VerticalForm.SIDEWAYS -> PieceKind.SIDEWAYS
                    })
                    index = next
                }
                else -> {
                    var end = next
                    while (end < line.length) {
                        val c = line.codePointAt(end)
                        if (c == ' '.code || c == '\t'.code || VerticalGlyphs.isIdeographic(c)) break
                        end += Character.charCount(c)
                    }
                    val across = vertical && VerticalGlyphs.isAcross(line.substring(index, end), tateChuYoko)
                    add(index, end, if (across) PieceKind.ACROSS else PieceKind.WORD); index = end
                }
            }
        }
        return result
    }

    /**
     * Greedy lines no longer than [maxAdvance] (null keeps one line). A word longer than a whole line
     * breaks between letters; a ruby base or a kinsoku pair overflows rather than split.
     */
    fun breakLines(line: String, pieces: List<TextPiece>, maxAdvance: Float?, rubyRanges: List<IntRange>,
                   size: Float, measure: TextMeasure): List<List<TextPiece>> {
        if (maxAdvance == null || pieces.isEmpty()) return listOf(pieces)
        val lines = mutableListOf<List<TextPiece>>()
        var current = mutableListOf<TextPiece>()
        var advance = 0f
        fun place(segment: List<TextPiece>, allowSplit: Boolean) {
            val visible = segment.dropLastWhile { it.kind == PieceKind.SPACE }.sumOf { it.advance.toDouble() }.toFloat()
            if (current.isNotEmpty() && advance + visible > maxAdvance + EPSILON) {
                lines += current; current = mutableListOf(); advance = 0f
            }
            val single = segment.singleOrNull()
            if (allowSplit && current.isEmpty() && visible > maxAdvance + EPSILON && single?.kind == PieceKind.WORD &&
                line.codePointCount(single.start, single.end) > 1 && rubyRanges.none { single.start in it || single.end - 1 in it }) {
                var start = single.start
                while (start < single.end) {
                    val end = start + Character.charCount(line.codePointAt(start))
                    place(listOf(TextPiece(start, end, PieceKind.WORD, measure.width(line.substring(start, end), size))), false)
                    start = end
                }
                return
            }
            current += segment
            advance += segment.sumOf { it.advance.toDouble() }.toFloat()
        }
        segments(line, pieces, rubyRanges).forEach { place(it, true) }
        if (current.isNotEmpty() || lines.isEmpty()) lines += current
        return lines
    }

    private fun segments(line: String, pieces: List<TextPiece>, rubyRanges: List<IntRange>): List<List<TextPiece>> {
        val result = mutableListOf<MutableList<TextPiece>>()
        pieces.forEachIndexed { index, piece ->
            if (index == 0 || canBreakBefore(line, pieces[index - 1], piece, rubyRanges)) result += mutableListOf(piece)
            else result.last() += piece
        }
        return result
    }

    private fun canBreakBefore(line: String, previous: TextPiece, piece: TextPiece, rubyRanges: List<IntRange>): Boolean {
        if (rubyRanges.any { piece.start in it && piece.start != it.first }) return false
        if (piece.kind == PieceKind.SPACE) return false
        if (line.codePointAt(piece.start) in VerticalGlyphs.noLineStart) return false
        if (line.codePointBefore(previous.end) in VerticalGlyphs.noLineEnd) return false
        if (previous.kind == PieceKind.SPACE) return true
        return breaksFreely(line, previous) || breaksFreely(line, piece)
    }

    private fun breaksFreely(line: String, piece: TextPiece): Boolean =
        piece.kind == PieceKind.ACROSS || VerticalGlyphs.isIdeographic(line.codePointAt(piece.start))

    private const val EPSILON = .01f
}
