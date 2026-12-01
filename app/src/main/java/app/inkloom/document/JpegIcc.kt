package app.inkloom.document

import java.io.ByteArrayOutputStream

/**
 * An ICC profile in a JPEG, as APP2 "ICC_PROFILE" segments right after the start marker (the
 * ICC specification's embedding; a profile larger than one segment is split into numbered parts).
 */
object JpegIcc {
    private const val SEGMENT_DATA = 65_519 // 65535 - 2 (length) - 14 (signature) - 2 (sequence and count)
    private val SIGNATURE = "ICC_PROFILE\u0000".toByteArray(Charsets.ISO_8859_1)

    /** [jpeg] with [profile] embedded; any profile it already carried is dropped. */
    fun embed(jpeg: ByteArray, profile: ByteArray): ByteArray {
        require(jpeg.size >= 4 && jpeg[0] == 0xFF.toByte() && jpeg[1] == 0xD8.toByte()) { "Not a JPEG" }
        val parts = (profile.size + SEGMENT_DATA - 1) / SEGMENT_DATA
        require(parts in 1..255) { "ICC profile too large for JPEG" }
        val out = ByteArrayOutputStream(jpeg.size + profile.size + parts * 20)
        out.write(jpeg, 0, 2)
        for (index in 0 until parts) {
            val start = index * SEGMENT_DATA
            val length = minOf(SEGMENT_DATA, profile.size - start)
            val segment = 2 + SIGNATURE.size + 2 + length
            out.write(0xFF); out.write(0xE2); out.write(segment ushr 8); out.write(segment and 0xFF)
            out.write(SIGNATURE); out.write(index + 1); out.write(parts)
            out.write(profile, start, length)
        }
        // Copy the rest, leaving out earlier ICC segments.
        var position = 2
        while (position + 4 <= jpeg.size && jpeg[position] == 0xFF.toByte()) {
            val marker = jpeg[position + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break
            val length = ((jpeg[position + 2].toInt() and 0xFF) shl 8) or (jpeg[position + 3].toInt() and 0xFF)
            val end = position + 2 + length
            if (end > jpeg.size) break
            val icc = marker == 0xE2 && length >= 2 + SIGNATURE.size &&
                jpeg.copyOfRange(position + 4, position + 4 + SIGNATURE.size).contentEquals(SIGNATURE)
            if (!icc) out.write(jpeg, position, end - position)
            position = end
        }
        out.write(jpeg, position, jpeg.size - position)
        return out.toByteArray()
    }

    /** The profile a JPEG carries, joined from its ICC segments in order; null when it has none. */
    fun read(jpeg: ByteArray): ByteArray? {
        val parts = sortedMapOf<Int, ByteArray>()
        var position = 2
        while (position + 4 <= jpeg.size && jpeg[position] == 0xFF.toByte()) {
            val marker = jpeg[position + 1].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break
            val length = ((jpeg[position + 2].toInt() and 0xFF) shl 8) or (jpeg[position + 3].toInt() and 0xFF)
            val end = position + 2 + length
            if (end > jpeg.size) break
            if (marker == 0xE2 && length >= 2 + SIGNATURE.size + 2 &&
                jpeg.copyOfRange(position + 4, position + 4 + SIGNATURE.size).contentEquals(SIGNATURE)) {
                val sequence = jpeg[position + 4 + SIGNATURE.size].toInt() and 0xFF
                parts[sequence] = jpeg.copyOfRange(position + 4 + SIGNATURE.size + 2, end)
            }
            position = end
        }
        if (parts.isEmpty()) return null
        return ByteArrayOutputStream().also { out -> parts.values.forEach(out::write) }.toByteArray()
    }
}
