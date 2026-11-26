package app.inkloom.document

import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import java.security.MessageDigest

/**
 * The brush a vector line keeps (CSP's vector brush shapes): the library brush it came from and
 * a frozen [preset] snapshot, so the line re-renders the same after the brush is edited or
 * deleted. [seed] fixes the line's random dabs; the same seed paints the same pixels.
 */
@Serializable
data class VectorStrokeBrush(
    /** The library brush the line was drawn with or given. */
    val presetId: String,
    /** Key of [preset] in the layer's brush table on disk. */
    val snapshot: String,
    val seed: Long,
    /** Sub colour for colour jitter towards it. */
    val subColorArgb: Int = WHITE,
    /** Filled in from the layer's brush table when a document is read; null when it is missing. */
    @Transient val preset: BrushPresetV5? = null,
) {
    init { require(seed > 0L) { "A vector brush seed is positive" } }

    /** This brush given to the line [strokeId], keeping [seed] when the line already had one. */
    fun forLine(strokeId: String, seed: Long?): VectorStrokeBrush = copy(seed = seed ?: seedFor(strokeId))

    companion object {
        private const val WHITE = -1

        fun of(preset: BrushPresetV5, seed: Long, subColorArgb: Int = WHITE) =
            VectorStrokeBrush(preset.identity.id, key(preset), seed, subColorArgb, preset)

        /** A short content hash of [preset]: equal snapshots share one table entry. */
        fun key(preset: BrushPresetV5): String {
            // Every stroke of one brush asks for the same preset object; hash it once.
            lastKey?.takeIf { it.first === preset }?.let { return it.second }
            val key = MessageDigest.getInstance("SHA-256").digest(BrushPresetV5Codec.encode(preset).toByteArray(Charsets.UTF_8))
                .take(KEY_BYTES).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
            lastKey = preset to key
            return key
        }

        @Volatile private var lastKey: Pair<BrushPresetV5, String>? = null

        /** A positive seed that depends only on [strokeId]. */
        fun seedFor(strokeId: String): Long {
            var hash = -0x340d631b7bdddcdbL
            strokeId.forEach { hash = (hash xor it.code.toLong()) * 0x100000001b3L }
            return (hash and Long.MAX_VALUE).coerceAtLeast(1L)
        }

        private const val KEY_BYTES = 8
    }
}
