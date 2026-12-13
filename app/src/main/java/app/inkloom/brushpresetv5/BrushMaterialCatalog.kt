package app.inkloom.brushpresetv5

import app.inkloom.document.TextureSampling
import app.inkloom.engine.v5.material.BrushTipMask

/**
 * What the brush settings' Shape and Texture menus offer of Inkloom's own: the built-in paper
 * textures of the source editor and the built-in shapes, all drawn by code ([BrushSourceImages]).
 * A pick is stored as [BrushMaterials.BUILT_IN] + "shape/…" or "texture/…", so it is drawn again
 * wherever the brush goes, without a file.
 */
object BrushMaterialCatalog {
    enum class Kind { SHAPE, TEXTURE }

    data class Entry(val id: String, val kind: Kind, val english: String, val chinese: String) {
        val source: String get() = BrushMaterials.BUILT_IN + kind.name.lowercase() + "/" + id
        /** The strength a pick starts at, as in the reference: shapes at half, textures nearly full. */
        val defaultStrength: Float get() = if (kind == Kind.SHAPE) .5f else .95f
    }

    val shapes: List<Entry> = BuiltInBrushShape.entries.map { Entry(it.name.lowercase(), Kind.SHAPE, it.english, it.chinese) }
    val textures: List<Entry> = BuiltInBrushSource.entries.filter { it.grain }
        .map { Entry(it.name.lowercase(), Kind.TEXTURE, it.english, it.chinese) }

    fun entries(kind: Kind): List<Entry> = if (kind == Kind.SHAPE) shapes else textures

    fun entry(source: String?): Entry? = source?.let { s -> (shapes + textures).firstOrNull { it.source == s } }

    /** The image of [entry], as the source editor would make it. */
    fun pixels(entry: Entry): SourcePixels = when (entry.kind) {
        Kind.SHAPE -> BrushSourceImages.generate(BuiltInBrushShape.valueOf(entry.id.uppercase()))
        Kind.TEXTURE -> BrushSourceImages.generate(BuiltInBrushSource.valueOf(entry.id.uppercase()))
    }

    private val masks = HashMap<String, BrushTipMask>()

    /**
     * The coverage mask of a built-in [source], read as a picked image would be (dark keeps paint);
     * null for anything else. Each is made once and kept: 64 KB for a shape, 256 KB for a texture.
     */
    @Synchronized
    fun mask(source: String?): BrushTipMask? {
        val entry = entry(source) ?: return null
        return masks.getOrPut(entry.source) {
            val image = pixels(entry)
            BrushTipMask(image.width, image.height, ByteArray(image.argb.size) { index ->
                val pixel = image.argb[index]
                val luminance = ((pixel ushr 16 and 255) * .299f + (pixel ushr 8 and 255) * .587f + (pixel and 255) * .114f) / 255f
                val coverage = TextureSampling.mask(TextureSampling.effectiveLuminance(luminance, (pixel ushr 24 and 255) / 255f), 0f, 0f, false, false)
                (coverage * 255f + .5f).toInt().coerceIn(0, 255).toByte()
            })
        }
    }
}
