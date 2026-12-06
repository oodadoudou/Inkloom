package app.inkloom.brushpresetv5

import kotlinx.serialization.json.Json

/** Durable codec for Brush Preset Format V5. Legacy schemas are rejected, never migrated. */
object BrushPresetV5Codec {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        explicitNulls = true
    }

    fun encode(preset: BrushPresetV5): String =
        json.encodeToString(BrushPresetV5.serializer(), textures(preset) { it.copy(legacyMode = null) })

    fun decodeOrNull(value: String?): BrushPresetV5? = value?.takeIf(String::isNotBlank)?.let { raw ->
        runCatching { json.decodeFromString(BrushPresetV5.serializer(), raw) }
            .getOrNull()
            ?.takeIf { it.schemaVersion == 5 }
            ?.let { it.copy(engineOptions = EngineOptions(app.inkloom.document.LegacyKeys.options(it.engineOptions.values))) }
            ?.let { preset -> textures(preset, TextureGrainSettings::migrated) }
    }

    /** Texture modes saved before CSP's own codes are read under the new ones (the old value stays in legacyMode until saved). */
    private fun textures(preset: BrushPresetV5, change: (TextureGrainSettings) -> TextureGrainSettings): BrushPresetV5 =
        if (preset.textureGrain?.legacyMode == null && preset.dual?.textureGrain?.legacyMode == null) preset
        else preset.copy(textureGrain = preset.textureGrain?.let(change), dual = preset.dual?.let { it.copy(textureGrain = it.textureGrain?.let(change)) })
}
