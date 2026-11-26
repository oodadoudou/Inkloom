package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Animated PNG: full-colour frames with alpha and a delay each, looping forever. Every frame is
 * stored whole (no frame-to-frame cropping); pixel art compresses well anyway.
 */
object ApngEncoder {
    fun write(out: OutputStream, frames: List<IntArray>, width: Int, height: Int, delaysMs: List<Int>) {
        require(frames.isNotEmpty() && frames.all { it.size == width * height })
        val data = DataOutputStream(out)
        data.write(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10))
        chunk(data, "IHDR") { it.writeInt(width); it.writeInt(height); it.write(8); it.write(6); it.write(0); it.write(0); it.write(0) }
        chunk(data, "acTL") { it.writeInt(frames.size); it.writeInt(0) }
        var sequence = 0
        frames.forEachIndexed { index, frame ->
            chunk(data, "fcTL") {
                it.writeInt(sequence++); it.writeInt(width); it.writeInt(height); it.writeInt(0); it.writeInt(0)
                // Delay as a fraction: milliseconds over 1000.
                it.writeShort(delaysMs.getOrElse(index) { 100 }.coerceIn(1, 65535)); it.writeShort(1000)
                it.write(1); it.write(0) // clear to transparent after the frame; draw over nothing
            }
            val compressed = deflate(rows(frame, width, height))
            if (index == 0) chunk(data, "IDAT") { it.write(compressed) }
            else chunk(data, "fdAT") { it.writeInt(sequence++); it.write(compressed) }
        }
        chunk(data, "IEND") {}
        data.flush()
    }

    /** RGBA rows, each led by filter type 0. */
    private fun rows(pixels: IntArray, width: Int, height: Int): ByteArray {
        val raw = ByteArray(height * (1 + width * 4))
        var k = 0
        for (y in 0 until height) {
            raw[k++] = 0
            for (x in 0 until width) {
                val p = pixels[y * width + x]
                raw[k++] = (p shr 16).toByte(); raw[k++] = (p shr 8).toByte(); raw[k++] = p.toByte(); raw[k++] = (p ushr 24).toByte()
            }
        }
        return raw
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        deflater.setInput(bytes); deflater.finish()
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        deflater.end()
        return out.toByteArray()
    }

    private fun chunk(out: DataOutputStream, type: String, body: (DataOutputStream) -> Unit) {
        val bytes = ByteArrayOutputStream()
        body(DataOutputStream(bytes))
        val content = bytes.toByteArray()
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.writeInt(content.size)
        out.write(typeBytes); out.write(content)
        val crc = CRC32(); crc.update(typeBytes); crc.update(content)
        out.writeInt(crc.value.toInt())
    }
}
