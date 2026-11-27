package app.inkloom.ui

import app.inkloom.settings.UiLanguage

/**
 * The names Inkloom gives new layers ("Layer 2", "Folder 1", "Background") are stored in English;
 * they show in the interface language. A name the user typed shows as typed.
 */
internal object LayerDisplayName {
    private val numbered = Regex("""^(Layer|Folder|Vector|Adjustment) (\d+)$""")
    private val chinese = mapOf("Layer" to "图层", "Folder" to "文件夹", "Vector" to "矢量", "Adjustment" to "调整")

    fun of(name: String, language: UiLanguage): String {
        if (language != UiLanguage.SIMPLIFIED_CHINESE) return name
        if (name == "Background") return "纸张"
        val match = numbered.matchEntire(name) ?: return name
        return "${chinese.getValue(match.groupValues[1])} ${match.groupValues[2]}"
    }
}
