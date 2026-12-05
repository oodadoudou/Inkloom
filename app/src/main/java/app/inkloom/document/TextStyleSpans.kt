package app.inkloom.document

import kotlinx.serialization.Serializable

/**
 * CSP's style on part of a text: characters [start] until [end] in their own size (page units),
 * colour or font (`system:` / `font:` reference); a null value keeps the text object's own.
 */
@Serializable
data class TextStyleSpan(val start: Int, val end: Int, val size: Float? = null, val colorArgb: Long? = null, val fontFamily: String? = null,
                         /** CSP's Manual kerning: extra space after each of these characters, in em of their size. */
                         val kern: Float? = null) {
    val plain: Boolean get() = size == null && colorArgb == null && fontFamily == null && (kern == null || kern == 0f)
    fun sameStyle(other: TextStyleSpan) = size == other.size && colorArgb == other.colorArgb && fontFamily == other.fontFamily && kern == other.kern
}

/** A style on display line [line], characters [start] until [end] of it. */
data class LineStyle(val line: Int, val start: Int, val end: Int, val size: Float?, val colorArgb: Long?, val fontFamily: String?, val kern: Float? = null)

object TextStyleSpans {
    /** In-range, non-empty spans that style something, in text order, none overlapping (the later one wins). */
    fun valid(text: String, spans: List<TextStyleSpan>): List<TextStyleSpan> =
        if (spans.isEmpty()) spans else encode(perCharacter(text.length, spans))

    /** [spans] with characters [start] until [end] restyled by [change]; neighbours with the same style merge. */
    fun apply(text: String, spans: List<TextStyleSpan>, start: Int, end: Int, change: (TextStyleSpan) -> TextStyleSpan): List<TextStyleSpan> {
        val from = start.coerceIn(0, text.length); val to = end.coerceIn(from, text.length)
        if (from == to) return valid(text, spans)
        val chars = perCharacter(text.length, spans)
        for (i in from until to) chars[i] = change(chars[i] ?: TextStyleSpan(i, i + 1)).let { if (it.plain) null else it }
        return encode(chars)
    }

    /** Spans after [old] became [new]: kept on their characters; letters typed inside a span take its style. */
    fun reconcile(old: String, new: String, spans: List<TextStyleSpan>): List<TextStyleSpan> {
        if (old == new || spans.isEmpty()) return spans
        val limit = minOf(old.length, new.length)
        var prefix = 0
        while (prefix < limit && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < limit - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        val editEnd = old.length - suffix
        val shift = new.length - old.length
        fun map(p: Int, isEnd: Boolean) = when {
            p < prefix || (p == prefix && !isEnd) -> p
            p >= editEnd -> p + shift
            else -> if (isEnd) prefix + (new.length - suffix - prefix) else prefix
        }
        return valid(new, spans.map { it.copy(start = map(it.start, false), end = map(it.end, true)) })
    }

    /** Spans moved onto display lines (after any list marker), split at line breaks. */
    fun lineStyles(text: String, listStyle: TextListStyle, spans: List<TextStyleSpan>): List<LineStyle> {
        if (spans.isEmpty()) return emptyList()
        val raw = text.lines()
        val display = RichTextFormatter.lines(text, listStyle)
        val starts = raw.runningFold(0) { offset, line -> offset + line.length + 1 }
        return valid(text, spans).flatMap { span ->
            raw.indices.mapNotNull { line ->
                val lineStart = starts[line]; val lineEnd = lineStart + raw[line].length
                val s = maxOf(span.start, lineStart); val e = minOf(span.end, lineEnd)
                if (s >= e) null else {
                    val prefix = display.getOrNull(line)?.let { it.length - raw[line].length } ?: 0
                    LineStyle(line, s - lineStart + prefix, e - lineStart + prefix, span.size, span.colorArgb, span.fontFamily, span.kern)
                }
            }
        }
    }

    private fun perCharacter(length: Int, spans: List<TextStyleSpan>): Array<TextStyleSpan?> {
        val chars = arrayOfNulls<TextStyleSpan>(length)
        spans.forEach { span -> for (i in span.start.coerceAtLeast(0) until span.end.coerceAtMost(length)) if (!span.plain) chars[i] = span }
        return chars
    }

    private fun encode(chars: Array<TextStyleSpan?>): List<TextStyleSpan> {
        val out = mutableListOf<TextStyleSpan>()
        var i = 0
        while (i < chars.size) {
            val style = chars[i]
            if (style == null) { i++; continue }
            var j = i + 1
            while (j < chars.size && chars[j]?.sameStyle(style) == true) j++
            out += style.copy(start = i, end = j)
            i = j
        }
        return out
    }
}
