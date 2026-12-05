package app.inkloom.document

/** Turns a text object into a [TextLayoutSpec], and fits its box to its lines. */
object TextElementLayout {
    fun spec(text: PageElement.Text, scale: Float, boxWidth: Float, boxHeight: Float, clip: Boolean = !text.autoFit && !text.centered): TextLayoutSpec =
        TextLayoutSpec(
            lines = RichTextFormatter.lines(text.text, text.listStyle),
            ruby = lineRuby(text.text, text.listStyle, text.ruby),
            size = text.textSize * scale,
            lineSpacing = text.lineSpacing.coerceIn(.8f, 2f),
            letterSpacing = text.letterSpacing.coerceIn(-.1f, .5f),
            boxWidth = boxWidth,
            boxHeight = boxHeight,
            alignment = text.alignment,
            wrap = text.wrap,
            vertical = text.vertical,
            clip = clip,
            centered = text.centered,
            horizontalRatio = text.horizontalRatio.takeIf(Float::isFinite)?.coerceIn(RATIO_RANGE) ?: 1f,
            verticalRatio = text.verticalRatio.takeIf(Float::isFinite)?.coerceIn(RATIO_RANGE) ?: 1f,
            tateChuYoko = text.tateChuYoko,
            // Style sizes are page units like the text size, so they scale the same way.
            styles = TextStyleSpans.lineStyles(text.text, text.listStyle, text.styles).map { it.copy(size = it.size?.times(scale)) },
            justify = text.look.justify,
            framePosition = text.look.framePosition,
            rubyScale = text.look.ruby.normalized().scale,
            rubyAlignment = text.look.ruby.alignment,
            rubyShift = text.look.ruby.normalized().position * scale,
            rubyLift = text.look.ruby.normalized().distance * scale,
            rubyFont = text.look.ruby.font,
            rubySpace = text.look.ruby.normalized().wordSpace,
        )

    /** The ratios a text object may carry (25 % to 400 %). */
    val RATIO_RANGE = .25f..4f

    /** Ruby spans moved onto display lines (after any list marker); spans across a line break are dropped. */
    fun lineRuby(text: String, listStyle: TextListStyle, spans: List<RubySpan>): List<LineRuby> {
        if (spans.isEmpty()) return emptyList()
        val raw = text.lines()
        val display = RichTextFormatter.lines(text, listStyle)
        val starts = raw.runningFold(0) { offset, line -> offset + line.length + 1 }
        return RubySpans.valid(text, spans).mapNotNull { span ->
            val line = starts.indexOfLast { it <= span.start }.takeIf { it in raw.indices } ?: return@mapNotNull null
            val start = span.start - starts[line]
            val end = span.end - starts[line]
            if (end > raw[line].length) return@mapNotNull null
            val prefix = display[line].length - raw[line].length
            LineRuby(line, start + prefix, end + prefix, span.text)
        }
    }

    /**
     * The box fitted to the laid-out lines when [PageElement.Text.autoFit] is on: the height, or for
     * vertical text the width, keeping the right edge where the first column starts.
     */
    fun fitted(text: PageElement.Text, pageWidth: Float, measure: TextMeasure): PageElement.Text {
        if (!text.autoFit) return text
        val layout = TextLayoutEngine.layout(spec(text, 1f, text.width, text.height, clip = false), measure)
        val extent = layout.extent.coerceAtLeast(text.textSize)
        return if (!text.vertical) text.copy(height = extent)
        else text.copy(width = extent, x = text.x + (text.width - extent) / pageWidth.coerceAtLeast(1f))
    }
}

/** Keeps ruby attached to its base characters while the text is edited. */
object RubySpans {
    /** In-range, non-empty, non-overlapping spans in text order. */
    fun valid(text: String, spans: List<RubySpan>): List<RubySpan> {
        var end = 0
        return spans.filter { it.start >= 0 && it.end <= text.length && it.start < it.end && it.text.isNotBlank() }
            .sortedBy(RubySpan::start)
            .filter { span -> (span.start >= end).also { if (it) end = span.end } }
    }

    /** Spans after [old] became [new]: spans before or after the edit stay on their characters, edited ones go. */
    fun reconcile(old: String, new: String, spans: List<RubySpan>): List<RubySpan> {
        if (old == new || spans.isEmpty()) return spans
        val limit = minOf(old.length, new.length)
        var prefix = 0
        while (prefix < limit && old[prefix] == new[prefix]) prefix++
        var suffix = 0
        while (suffix < limit - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        val editEnd = old.length - suffix
        val shift = new.length - old.length
        return spans.mapNotNull { span ->
            when {
                span.end <= prefix -> span
                span.start >= editEnd -> span.copy(start = span.start + shift, end = span.end + shift)
                else -> null
            }
        }
    }

    /** Adds ruby over the first unruby'd occurrence of [base]; null when it is not in the text. */
    fun add(text: String, spans: List<RubySpan>, base: String, ruby: String): List<RubySpan>? {
        if (base.isEmpty() || ruby.isBlank()) return null
        var from = text.indexOf(base)
        while (from >= 0) {
            val end = from + base.length
            if (spans.none { it.start < end && from < it.end }) return (spans + RubySpan(from, end, ruby.trim())).sortedBy(RubySpan::start)
            from = text.indexOf(base, from + 1)
        }
        return null
    }
}
