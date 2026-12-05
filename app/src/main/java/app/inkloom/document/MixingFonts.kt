package app.inkloom.document

import kotlinx.serialization.Serializable

/** The character types a CSP mixing font sets a font and letter size for. */
@Serializable
enum class MixingCharacterType {
    KANJI, HIRAGANA, KATAKANA, FULL_WIDTH_ALPHANUMERIC, HALF_WIDTH_ALPHANUMERIC, SYMBOL;

    companion object {
        /** The type of [codePoint]; null for spaces, line breaks and letters of other scripts (they take the default font). */
        fun of(codePoint: Int): MixingCharacterType? = when {
            Character.isWhitespace(codePoint) -> null
            codePoint in '0'.code..'9'.code || codePoint in 'A'.code..'Z'.code || codePoint in 'a'.code..'z'.code -> HALF_WIDTH_ALPHANUMERIC
            codePoint in 0xFF10..0xFF19 || codePoint in 0xFF21..0xFF3A || codePoint in 0xFF41..0xFF5A -> FULL_WIDTH_ALPHANUMERIC
            Character.UnicodeBlock.of(codePoint) == Character.UnicodeBlock.HIRAGANA -> HIRAGANA
            Character.UnicodeBlock.of(codePoint).let { it == Character.UnicodeBlock.KATAKANA || it == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS } ||
                codePoint in 0xFF66..0xFF9D -> KATAKANA
            Character.isIdeographic(codePoint) -> KANJI
            Character.isLetter(codePoint) -> null
            else -> SYMBOL
        }
    }
}

/** One character type's setting in a mixing font: its own font and letter size (percent of the text size) when [enabled]. */
@Serializable
data class MixingFontPart(val type: MixingCharacterType, val enabled: Boolean = false, val font: String? = null, val sizePercent: Float = 100f) {
    fun normalized(): MixingFontPart = copy(sizePercent = sizePercent.takeIf(Float::isFinite)?.coerceIn(SIZE_RANGE) ?: 100f)

    companion object {
        val SIZE_RANGE = 10f..400f
    }
}

/** CSP's Mixing font: a named font that sets each character type in its own font and size; [defaultFont] for the rest. */
@Serializable
data class MixingFont(val name: String, val defaultFont: String? = null,
                      val parts: List<MixingFontPart> = MixingCharacterType.entries.map { MixingFontPart(it) }) {
    fun part(type: MixingCharacterType): MixingFontPart? = parts.firstOrNull { it.type == type && it.enabled }?.normalized()
}

/** Applies a mixing font to newly entered text, as CSP does; text entered before keeps its fonts. */
object MixingFonts {
    /**
     * [text] with characters from [from] on set in [mixing]: the default font for them, and per enabled
     * character type its font and letter size as style spans. A whole new text ([from] 0) takes the
     * default font as its own.
     */
    fun applied(text: PageElement.Text, from: Int, mixing: MixingFont): PageElement.Text {
        val start = from.coerceIn(0, text.text.length)
        val base = if (start == 0) text.copy(fontFamily = mixing.defaultFont ?: text.fontFamily) else text
        var styles = base.styles
        var i = start
        while (i < base.text.length) {
            val cp = base.text.codePointAt(i)
            val next = i + Character.charCount(cp)
            val part = MixingCharacterType.of(cp)?.let(mixing::part)
            val font = part?.font ?: mixing.defaultFont
            val size = part?.sizePercent?.takeIf { it != 100f }?.let { base.textSize * it / 100f }
            if (font != base.fontFamily || size != null) styles = TextStyleSpans.apply(base.text, styles, i, next) {
                it.copy(fontFamily = font.takeIf { f -> f != base.fontFamily }, size = size)
            }
            i = next
        }
        return base.copy(styles = styles)
    }
}
