package app.inkloom.settings

import app.inkloom.document.InkTextAlignment
import app.inkloom.document.PageElement
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** CSP's "How to add": where typed text goes when a text is selected. */
@Serializable
enum class TextAddMode {
    /** Create layer always: every text is a new text object. */
    NEW,
    /** Add to selected text: joins the selected text as a new line. */
    SELECTED,
    /** Auto detect where to insert: joins the selected text when placed inside its frame. */
    AUTO,
}

/** The Text tool's settings (CSP's Tool Settings for Text): what the next text placed starts with. */
@Serializable
data class TextToolSettings(
    /** `system:<family>`, `font:<id>` or null for the default font, as [PageElement.Text.fontFamily]. */
    val font: String? = null,
    /** In page units, as [PageElement.Text.textSize]. */
    val size: Float = DEFAULT_SIZE,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val alignment: InkTextAlignment = InkTextAlignment.START,
    val vertical: Boolean = false,
    /** CSP's text edge, in page units; 0 is none. */
    val edge: Float = 0f,
    /** Line pitch as a share of the size (CSP's line space in %). */
    val lineSpacing: Float = DEFAULT_LINE_SPACING,
    /** Extra space between letters, in em (CSP's character spacing in %). */
    val letterSpacing: Float = 0f,
    val horizontalRatio: Float = 1f,
    val verticalRatio: Float = 1f,
    /** Background colour with its opacity as alpha; null is none. */
    val background: Long? = null,
    /** Auto TateChuYoko letters, 0 (none) to 4. */
    val tateChuYoko: Int = DEFAULT_TATE_CHU_YOKO,
    val howToAdd: TextAddMode = TextAddMode.NEW,
    /** CSP's Circular text sub tool with Circular arrangement on: new text goes round this circle. */
    val circle: app.inkloom.document.TextCircle? = null,
    /** CSP's further text settings drawn on the text: strikethrough, outline, justify, position in frame, OpenType, skew (H), flips, ruby. */
    val look: app.inkloom.document.TextLook = app.inkloom.document.TextLook(),
    val more: TextToolMore = TextToolMore(),
) {
    /** [look] with the anti-aliasing [more] asks for: Canvas is smooth unless the canvas's expression colour is monochrome. */
    val drawnLook: app.inkloom.document.TextLook get() = drawnLook(null)

    fun drawnLook(expression: app.inkloom.document.LayerExpressionMode?): app.inkloom.document.TextLook = look.normalized().copy(antiAlias = when (more.antiAlias) {
        TextAntiAlias.OFF -> false
        TextAntiAlias.ON -> true
        TextAntiAlias.CANVAS -> expression != app.inkloom.document.LayerExpressionMode.MONOCHROME
    })

    /** These settings within their ranges. */
    fun normalized(): TextToolSettings = copy(
        size = size.takeIf(Float::isFinite)?.coerceIn(sizeRange) ?: DEFAULT_SIZE,
        edge = edge.takeIf(Float::isFinite)?.coerceIn(edgeRange) ?: 0f,
        lineSpacing = lineSpacing.takeIf(Float::isFinite)?.coerceIn(lineSpacingRange) ?: DEFAULT_LINE_SPACING,
        letterSpacing = letterSpacing.takeIf(Float::isFinite)?.coerceIn(letterSpacingRange) ?: 0f,
        horizontalRatio = horizontalRatio.takeIf(Float::isFinite)?.coerceIn(ratioRange) ?: 1f,
        verticalRatio = verticalRatio.takeIf(Float::isFinite)?.coerceIn(ratioRange) ?: 1f,
        tateChuYoko = tateChuYoko.coerceIn(0, MAX_TATE_CHU_YOKO),
        circle = circle?.normalized(),
        look = look.normalized(),
        more = more.normalized(),
    )

    /** [text] set in these settings, on a canvas of [expression]. */
    fun applied(text: PageElement.Text, colorArgb: Long, subArgb: Long = colorArgb,
                expression: app.inkloom.document.LayerExpressionMode? = null): PageElement.Text = normalized().let { settings ->
        val more = settings.more
        text.copy(fontFamily = settings.font, textSize = settings.size, bold = settings.bold, italic = settings.italic,
            underline = settings.underline, alignment = settings.alignment, vertical = settings.vertical,
            edgeWidth = settings.edge, colorArgb = more.color(colorArgb, subArgb), lineSpacing = more.lineSpacing(settings.size, settings.lineSpacing),
            letterSpacing = more.letterSpacing(settings.letterSpacing),
            horizontalRatio = settings.horizontalRatio, verticalRatio = settings.verticalRatio, backgroundArgb = settings.background,
            tateChuYoko = settings.tateChuYoko, circle = settings.circle, edgeArgb = more.edgeColor, wrap = more.wrap || text.wrap,
            rotationDegrees = more.rotation, skewDegrees = more.skew, look = settings.drawnLook(expression)).let { set ->
            // A circular text's box holds the whole circle.
            settings.circle?.let { circle -> val side = app.inkloom.document.CircularTextLayout.boxSize(circle, settings.size)
                set.copy(width = side, height = side, wrap = false, autoFit = false, vertical = false) } ?: set
        }
    }

    /** [text] with only what changed from [old] to these settings, as CSP applies a tool change to the selected text. */
    fun changes(old: TextToolSettings, text: PageElement.Text, expression: app.inkloom.document.LayerExpressionMode? = null): PageElement.Text {
        val new = normalized()
        val before = old.normalized()
        var result = text
        fun <T> on(value: (TextToolSettings) -> T, set: PageElement.Text.(T) -> PageElement.Text) {
            if (value(new) != value(before)) result = result.set(value(new))
        }
        on({ it.font }) { copy(fontFamily = it) }
        on({ it.size }) { copy(textSize = it) }
        on({ it.bold }) { copy(bold = it) }
        on({ it.italic }) { copy(italic = it) }
        on({ it.underline }) { copy(underline = it) }
        on({ it.alignment }) { copy(alignment = it) }
        on({ it.vertical }) { copy(vertical = it) }
        on({ it.edge }) { copy(edgeWidth = it) }
        on({ it.more.lineSpacing(it.size, it.lineSpacing) }) { copy(lineSpacing = it) }
        on({ it.more.letterSpacing(it.letterSpacing) }) { copy(letterSpacing = it) }
        on({ it.horizontalRatio }) { copy(horizontalRatio = it) }
        on({ it.verticalRatio }) { copy(verticalRatio = it) }
        on({ it.background }) { copy(backgroundArgb = it) }
        on({ it.tateChuYoko }) { copy(tateChuYoko = it) }
        if (new.drawnLook(expression) != before.drawnLook(expression)) result = result.copy(look = new.drawnLook(expression).changedFrom(before.drawnLook(expression), result.look))
        result = new.more.changedFrom(before.more, result)
        // Switching between Text and Circular text never reshapes the selected text; the circle's settings change a circular one.
        if (new.circle != null && before.circle != null && text.circle != null && new.circle != before.circle) result = result.copy(circle = new.circle)
        return result
    }

    companion object {
        const val DEFAULT_SIZE = 42f
        const val DEFAULT_LINE_SPACING = 1.25f
        const val DEFAULT_TATE_CHU_YOKO = 2
        const val MAX_TATE_CHU_YOKO = 4
        val sizeRange = 6f..400f
        val edgeRange = 0f..24f
        val lineSpacingRange = .8f..2f
        val letterSpacingRange = -.1f..0.5f
        val ratioRange = .25f..4f
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(settings: TextToolSettings): String = json.encodeToString(serializer(), settings.normalized())

        /** The defaults when [text] is missing or damaged. */
        fun decode(text: String?): TextToolSettings =
            text?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }?.normalized()
                ?: TextToolSettings()
    }
}
