package app.inkloom.brushpresetv5

/**
 * Every image file a brush preset points at: its tips, its dual brush's tips, its own and its dual
 * brush's texture, and the images picked in the Shape and Texture menus. Brush files and library
 * backups carry these and move them to their own names, and back, with one list.
 */
object BrushPresetAssets {
    fun paths(preset: BrushPresetV5): List<String> = buildList {
        preset.tipTexture?.assetPath?.let(::add)
        preset.tipTexture?.assetPaths?.let(::addAll)
        preset.textureGrain?.assetPath?.let(::add)
        preset.dual?.tipAssetPaths?.let(::addAll)
        preset.dual?.textureGrain?.assetPath?.let(::add)
        addAll(BrushMaterials.assetPaths(preset))
    }.filter(String::isNotBlank)

    /** The files in an encoded preset; none when it has none or cannot be read. */
    fun paths(encoded: String?): List<String> = BrushPresetV5Codec.decodeOrNull(encoded)?.let(::paths).orEmpty()

    /** [preset] with each of its files moved by [move]. */
    fun remapped(preset: BrushPresetV5, move: (String) -> String): BrushPresetV5 {
        fun moved(path: String) = if (path.isBlank()) path else move(path)
        return BrushMaterials.remapped(preset, ::moved).copy(
            tipTexture = preset.tipTexture?.let { it.copy(assetPath = it.assetPath?.let(::moved), assetPaths = it.assetPaths.map(::moved)) },
            textureGrain = preset.textureGrain?.let { it.copy(assetPath = moved(it.assetPath)) },
            dual = preset.dual?.let { it.copy(tipAssetPaths = it.tipAssetPaths.map(::moved),
                textureGrain = it.textureGrain?.let { grain -> grain.copy(assetPath = moved(grain.assetPath)) }) },
        )
    }

    /**
     * [encoded] with each of its files moved by [move]; unchanged, byte for byte, when it points at
     * none. A file [move] cannot place fails, naming the brush's images as missing.
     */
    fun remappedEncoded(encoded: String?, move: (String) -> String?): String? {
        val preset = BrushPresetV5Codec.decodeOrNull(encoded) ?: return encoded
        if (paths(preset).isEmpty()) return encoded
        return BrushPresetV5Codec.encode(remapped(preset) { path -> requireNotNull(move(path)) { "A brush image is missing" } })
    }
}
