package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream

/** An ICC profile in a PNG, as its iCCP chunk right after the header (PNG 1.2). */
object PngIcc {
    private val SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    /** [png] with [profile] embedded; any iCCP or sRGB chunk it had is dropped, as the profile now speaks for it. */
    fun embed(png: ByteArray, profile: ByteArray, name: String = "ICC profile"): ByteArray {
        require(png.size > 33 && png.copyOfRange(0, 8).contentEquals(SIGNATURE)) { "Not a PNG" }
        val packed = ByteArrayOutputStream().also { DeflaterOutputStream(it).use { d -> d.write(profile) } }.toByteArray()
        val data = name.take(79).toByteArray(Charsets.ISO_8859_1) + byteArrayOf(0, 0) + packed
        val out = ByteArrayOutputStream(png.size + data.size + 12)
        out.write(png, 0, 8)
        var position = 8
        var inserted = false
        while (position + 8 <= png.size) {
            val length = ((png[position].toInt() and 255) shl 24) or ((png[position + 1].toInt() and 255) shl 16) or
                ((png[position + 2].toInt() and 255) shl 8) or (png[position + 3].toInt() and 255)
            val type = String(png, position + 4, 4, Charsets.ISO_8859_1)
            val end = position + 12 + length
            if (end > png.size) break
            if (type != "iCCP" && type != "sRGB") out.write(png, position, end - position)
            if (type == "IHDR" && !inserted) { chunk(out, "iCCP", data); inserted = true }
            position = end
        }
        return out.toByteArray()
    }

    /** The profile a PNG carries, or null. */
    fun read(png: ByteArray): ByteArray? {
        var position = 8
        while (position + 8 <= png.size) {
            val length = ((png[position].toInt() and 255) shl 24) or ((png[position + 1].toInt() and 255) shl 16) or
                ((png[position + 2].toInt() and 255) shl 8) or (png[position + 3].toInt() and 255)
            val type = String(png, position + 4, 4, Charsets.ISO_8859_1)
            if (type == "iCCP") {
                val data = png.copyOfRange(position + 8, position + 8 + length)
                val nameEnd = data.indexOf(0)
                return java.util.zip.InflaterInputStream(data.copyOfRange(nameEnd + 2, data.size).inputStream()).readBytes()
            }
            position += 12 + length
        }
        return null
    }

    private fun chunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.ISO_8859_1)
        DataOutputStream(out).apply { writeInt(data.size); write(typeBytes); write(data) }
        val crc = CRC32().apply { update(typeBytes); update(data) }
        DataOutputStream(out).writeInt(crc.value.toInt())
    }
}
