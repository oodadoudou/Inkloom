package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

/**
 * A colour scratch pad's pixels as a small file kept with its document: a header with the pad's
 * size, then its premultiplied ARGB pixels, deflated (a pad is mostly empty, so it shrinks to a few KB).
 */
object ColorScratchCodec {
    private const val MAGIC = 0x494b5343

    fun encode(width: Int, height: Int, pixels: IntArray): ByteArray {
        require(width > 0 && height > 0 && pixels.size == width * height) { "Scratch pad pixels do not match its size" }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { header ->
            header.writeInt(MAGIC); header.writeInt(width); header.writeInt(height)
            val body = DataOutputStream(DeflaterOutputStream(header))
            pixels.forEach(body::writeInt)
            body.flush(); body.close()
        }
        return bytes.toByteArray()
    }

    /** The pixels of a pad saved at this size; null when the file is of another size or not a scratch pad. */
    fun decode(bytes: ByteArray, width: Int, height: Int): IntArray? = runCatching {
        DataInputStream(bytes.inputStream()).use { header ->
            if (header.readInt() != MAGIC || header.readInt() != width || header.readInt() != height) return null
            DataInputStream(InflaterInputStream(header)).use { body -> IntArray(width * height) { body.readInt() } }
        }
    }.getOrNull()
}
