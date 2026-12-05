package app.inkloom.document

import kotlinx.serialization.Serializable

/** CSP's Justify (Line space/alignment): spreads wrapped lines to the frame; the last line of a paragraph aligns as named. */
@Serializable
enum class TextJustify { NONE, LAST_START, LAST_CENTER, LAST_END, ALL }

/** CSP's Position in frame: where the lines sit across the frame (top, centre, bottom; for vertical text right, centre, left). */
@Serializable
enum class TextFramePosition { START, CENTER, END }

/** CSP's Ruby alignment over its base characters. */
@Serializable
enum class RubyAlignment { CENTER, START, SPREAD }

/** CSP's Ruby settings: size as a share of the base size, font, alignment, and shifts in page units. */
@Serializable
data class RubyLook(
    val scale: Float = .5f,
    /** As [PageElement.Text.fontFamily]; null uses the text's own font. */
    val font: String? = null,
    val alignment: RubyAlignment = RubyAlignment.CENTER,
    /** Along the line, in page units. */
    val position: Float = 0f,
    /** Away from the base characters, in page units. */
    val distance: Float = 0f,
    /** CSP's Ruby word space: extra space between ruby letters, as a share of the ruby size. */
    val wordSpace: Float = 0f,
) {
    fun normalized(): RubyLook = copy(scale = scale.takeIf(Float::isFinite)?.coerceIn(SCALE_RANGE) ?: .5f,
        position = position.takeIf(Float::isFinite)?.coerceIn(-SHIFT_LIMIT, SHIFT_LIMIT) ?: 0f,
        distance = distance.takeIf(Float::isFinite)?.coerceIn(-SHIFT_LIMIT, SHIFT_LIMIT) ?: 0f,
        wordSpace = wordSpace.takeIf(Float::isFinite)?.coerceIn(WORD_SPACE_RANGE) ?: 0f)

    companion object {
        val SCALE_RANGE = .1f..1f
        const val SHIFT_LIMIT = 200f
        val WORD_SPACE_RANGE = -.5f..2f
    }
}

/**
 * How a text object is drawn beyond its font and size, as CSP's Text, Font, Line space/alignment,
 * Ruby and Transform settings: style, outline, justification, position in frame, anti-aliasing,
 * OpenType features, vertical skew and flips.
 */
@Serializable
data class TextLook(
    val strikethrough: Boolean = false,
    /** CSP's Outline: hollow letters; 0 off, 1 light, 2 bold. */
    val outline: Int = 0,
    val justify: TextJustify = TextJustify.NONE,
    val framePosition: TextFramePosition = TextFramePosition.START,
    val antiAlias: Boolean = true,
    /** Kerning Metrics: the font's own pair spacing; off is CSP's Manual. */
    val kerning: Boolean = true,
    /** Use half-width punctuation marks (CSP's alternate half metrics). */
    val halfMetrics: Boolean = true,
    val ligatures: Boolean = true,
    val contextualAlternates: Boolean = true,
    /** CSP's Skew (H): letters slanted vertically by this many degrees. */
    val verticalSkewDegrees: Float = 0f,
    val flipHorizontal: Boolean = false,
    val flipVertical: Boolean = false,
    val ruby: RubyLook = RubyLook(),
) {
    fun normalized(): TextLook = copy(outline = outline.coerceIn(0, 2),
        verticalSkewDegrees = verticalSkewDegrees.takeIf(Float::isFinite)?.coerceIn(-SKEW_LIMIT, SKEW_LIMIT) ?: 0f,
        ruby = ruby.normalized())

    /** The OpenType features these settings ask of the font, as [android.graphics.Paint.setFontFeatureSettings] takes them. */
    fun fontFeatures(vertical: Boolean): String = listOf(
        "kern" to kerning, "liga" to ligatures, "calt" to contextualAlternates,
        (if (vertical) "vhal" else "halt") to halfMetrics,
    ).joinToString(", ") { (tag, on) -> "'$tag' ${if (on) 1 else 0}" }

    /** The width of the stroke drawing hollow letters, for letters [size] tall; 0 when Outline is off. */
    fun outlineWidth(size: Float): Float = when (outline) { 1 -> size * LIGHT_OUTLINE; 2 -> size * BOLD_OUTLINE; else -> 0f }

    companion object {
        const val SKEW_LIMIT = 45f
        private const val LIGHT_OUTLINE = .03f
        private const val BOLD_OUTLINE = .06f
    }
}
