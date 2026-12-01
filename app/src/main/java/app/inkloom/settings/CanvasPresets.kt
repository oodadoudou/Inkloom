package app.inkloom.settings

import app.inkloom.document.CanvasUnit

/** A size registered with File > New's Register to preset: its name, width and height in [unit], and the resolution. */
data class CanvasPreset(val name: String, val width: Float, val height: Float, val unit: CanvasUnit, val dpi: Int)

/** Saved presets as text, one per line: name, width, height, unit and resolution separated by tabs. */
object CanvasPresetCodec {
    const val MAX_PRESETS = 50
    const val MAX_NAME = 60

    fun decode(text: String): List<CanvasPreset> = text.lineSequence().mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 5) return@mapNotNull null
        val width = parts[1].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: return@mapNotNull null
        val height = parts[2].toFloatOrNull()?.takeIf { it.isFinite() && it > 0f } ?: return@mapNotNull null
        val unit = CanvasUnit.entries.firstOrNull { it.name == parts[3] } ?: return@mapNotNull null
        val dpi = parts[4].toIntOrNull()?.takeIf { it in 1..2400 } ?: return@mapNotNull null
        CanvasPreset(parts[0].take(MAX_NAME).ifBlank { return@mapNotNull null }, width, height, unit, dpi)
    }.take(MAX_PRESETS).toList()

    fun encode(presets: List<CanvasPreset>): String = presets.take(MAX_PRESETS).joinToString("\n") { preset ->
        listOf(clean(preset.name), preset.width.toString(), preset.height.toString(), preset.unit.name, preset.dpi.toString()).joinToString("\t")
    }

    /** [presets] with [preset] added, replacing one of the same name. */
    fun added(presets: List<CanvasPreset>, preset: CanvasPreset): List<CanvasPreset> {
        val named = preset.copy(name = clean(preset.name))
        return (presets.filter { it.name != named.name } + named).takeLast(MAX_PRESETS)
    }

    private fun clean(name: String) = name.replace('\t', ' ').replace('\n', ' ').trim().take(MAX_NAME)
}
