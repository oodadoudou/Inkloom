package app.inkloom.settings

import app.inkloom.document.InkTextAlignment
import app.inkloom.document.PageElement
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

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
) {
    /** These settings within their ranges. */
    fun normalized(): TextToolSettings = copy(
        size = size.takeIf(Float::isFinite)?.coerceIn(sizeRange) ?: DEFAULT_SIZE,
        edge = edge.takeIf(Float::isFinite)?.coerceIn(edgeRange) ?: 0f,
    )

    /** [text] set in these settings. */
    fun applied(text: PageElement.Text, colorArgb: Long): PageElement.Text = normalized().let { settings ->
        text.copy(fontFamily = settings.font, textSize = settings.size, bold = settings.bold, italic = settings.italic,
            underline = settings.underline, alignment = settings.alignment, vertical = settings.vertical,
            edgeWidth = settings.edge, colorArgb = colorArgb)
    }

    companion object {
        const val DEFAULT_SIZE = 42f
        val sizeRange = 6f..400f
        val edgeRange = 0f..24f
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(settings: TextToolSettings): String = json.encodeToString(serializer(), settings.normalized())

        /** The defaults when [text] is missing or damaged. */
        fun decode(text: String?): TextToolSettings =
            text?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }?.normalized()
                ?: TextToolSettings()
    }
}
