package app.inkloom.settings

import app.inkloom.document.ExportSizeMode
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One page export's settings, as CSP's Export settings dialog keeps them. */
@Serializable
data class ExportSettings(
    /** A [app.inkloom.document.RasterFileFormat] name. */
    val format: String = "PNG",
    val quality: Int = DEFAULT_QUALITY,
    val sizeMode: ExportSizeMode = ExportSizeMode.SCALE,
    val scale: Float = 100f,
    /** Pixels; 0 is the page's size. */
    val width: Int = 0,
    val height: Int = 0,
    /** 0 is the page's resolution. */
    val dpi: Float = 0f,
    val includeBackground: Boolean = true,
    val includeDrafts: Boolean = false,
    /** An [app.inkloom.document.ExportColorMode] name. */
    val colorMode: String = "COLOR",
) {
    fun normalized(): ExportSettings = copy(
        quality = quality.coerceIn(1, 100),
        scale = scale.takeIf(Float::isFinite)?.coerceIn(1f, 1000f) ?: 100f,
        width = width.coerceIn(0, 8192), height = height.coerceIn(0, 8192),
        dpi = dpi.takeIf(Float::isFinite)?.coerceIn(0f, 2400f) ?: 0f,
    )

    companion object { const val DEFAULT_QUALITY = 95 }
}

@Serializable
data class NamedExportSettings(val name: String, val settings: ExportSettings)

/** The last export settings and the named presets; one settings field, kept in the settings backup. */
@Serializable
data class ExportPresets(val last: ExportSettings = ExportSettings(), val presets: List<NamedExportSettings> = emptyList()) {
    /** [settings] saved as [name], replacing a preset of the same name; a blank name changes nothing. */
    fun saved(name: String, settings: ExportSettings): ExportPresets {
        val key = name.trim().take(MAX_NAME)
        if (key.isEmpty()) return this
        val entry = NamedExportSettings(key, settings.normalized())
        val index = presets.indexOfFirst { it.name == key }
        val next = if (index >= 0) presets.toMutableList().also { it[index] = entry } else (presets + entry).takeLast(MAX_PRESETS)
        return copy(presets = next)
    }

    fun removed(name: String): ExportPresets = copy(presets = presets.filterNot { it.name == name })

    fun normalized(): ExportPresets = copy(last = last.normalized(),
        presets = presets.filter { it.name.isNotBlank() }.distinctBy { it.name }.takeLast(MAX_PRESETS).map { it.copy(settings = it.settings.normalized()) })

    companion object {
        const val MAX_PRESETS = 50
        const val MAX_NAME = 40
        private val json = Json { ignoreUnknownKeys = true }

        fun encode(value: ExportPresets): String = json.encodeToString(serializer(), value.normalized())

        /** The defaults when [text] is missing or damaged. */
        fun decode(text: String?): ExportPresets =
            text?.takeIf(String::isNotBlank)?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }?.normalized()
                ?: ExportPresets()
    }
}
