package app.inkloom.document

/** Extra space after each letter of a justified line: letter k moves along by k × [gap]. */
data class TextSpread(val gap: Float, private val offsets: List<Int>) {
    val none: Boolean get() = gap <= 0f

    /** The extra space before character [offset] of the line. */
    fun extraBefore(offset: Int): Float = if (none) 0f else gap * offsets.count { it < offset }
}

/** CSP's Justify: wrapped lines spread to the frame's edges; each paragraph's last line aligned as the setting names. */
object TextJustification {
    private val NONE = TextSpread(0f, emptyList())

    fun active(spec: TextLayoutSpec): Boolean = spec.wrap && spec.justify != TextJustify.NONE

    /** How a line aligns: its own alignment unless Justify is on. */
    fun alignment(spec: TextLayoutSpec, last: Boolean): InkTextAlignment {
        if (!active(spec)) return spec.alignment
        if (!last) return InkTextAlignment.START
        return when (spec.justify) {
            TextJustify.LAST_CENTER -> InkTextAlignment.CENTER
            TextJustify.LAST_END -> InkTextAlignment.END
            else -> InkTextAlignment.START
        }
    }

    /** The spread for a line of [text] with [slack] left in the frame; none for a last line unless Justify spreads all lines. */
    fun spread(spec: TextLayoutSpec, last: Boolean, text: String, slack: Float): TextSpread {
        if (!active(spec) || slack <= 0f || (last && spec.justify != TextJustify.ALL)) return NONE
        val offsets = letters(text).map { it.first }
        if (offsets.size < 2) return NONE
        return TextSpread(slack / (offsets.size - 1), offsets)
    }

    /** [text]'s letters (code points) with their character offsets. */
    fun letters(text: String): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        var i = 0
        while (i < text.length) {
            val next = text.offsetByCodePoints(i, 1)
            out += i to text.substring(i, next)
            i = next
        }
        return out
    }
}

/** CSP's Ruby alignment and shifts, for horizontal lines and vertical columns. */
object RubyPlacement {
    /** Ruby [text] over base characters from [left] to [right]. */
    fun row(text: String, left: Float, right: Float, baseline: Float, size: Float, spec: TextLayoutSpec, measure: TextMeasure, index: Int): List<PlacedRun> {
        val width = measure.width(text, size)
        val span = right - left
        val letters = TextJustification.letters(text)
        fun run(value: String, x: Float) = PlacedRun(value, x + spec.rubyShift, baseline, size, ruby = true, lineIndex = index, font = spec.rubyFont)
        return when {
            spec.rubyAlignment == RubyAlignment.START -> listOf(run(text, left))
            spec.rubyAlignment == RubyAlignment.SPREAD && letters.size > 1 && width < span -> {
                // 1-2-1: a half gap at each end, a full gap between letters.
                val gap = (span - width) / letters.size
                var x = left + gap / 2f
                letters.map { (_, letter) -> run(letter, x).also { x += measure.width(letter, size) + gap } }
            }
            else -> listOf(run(text, (left + right - width) / 2f))
        }
    }

    /** The step between ruby letters down a column whose base runs from top to bottom over [span]. */
    fun step(alignment: RubyAlignment, span: Float, count: Int, size: Float): Float =
        if (alignment == RubyAlignment.SPREAD && count > 1 && span > count * size) span / count else size

    /** Where the first ruby letter's top goes down the column. */
    fun start(alignment: RubyAlignment, top: Float, bottom: Float, count: Int, size: Float, step: Float): Float = when (alignment) {
        RubyAlignment.START -> top
        RubyAlignment.SPREAD -> if (step > size) top + (step - size) / 2f else (top + bottom) / 2f - count * size / 2f
        RubyAlignment.CENTER -> (top + bottom) / 2f - count * size / 2f
    }
}
