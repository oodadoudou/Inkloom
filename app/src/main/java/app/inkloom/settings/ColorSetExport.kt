package app.inkloom.settings

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A colour set written as CSP's own .cls or as Photoshop's .aco, the two formats CSP's Export color
 * set writes. The .cls follows the files CSP ships (`SLCC`, see [ClsFormat]).
 */
object ColorSetExport {
    fun cls(set: NamedColorSet): ByteArray = ClsFormat.encode(set.name, set.swatches)

    /** Version 1 (colours) then version 2 (colours with names), as Photoshop writes it. */
    fun aco(set: NamedColorSet): ByteArray {
        val output = ByteArrayOutputStream()
        fun short(value: Int) { output.write(value ushr 8 and 0xff); output.write(value and 0xff) }
        fun colour(argb: Int) {
            short(0) // RGB
            short((argb ushr 16 and 0xff) * 257); short((argb ushr 8 and 0xff) * 257); short((argb and 0xff) * 257); short(0)
        }
        short(1); short(set.swatches.size)
        set.swatches.forEach { colour(it.color) }
        short(2); short(set.swatches.size)
        set.swatches.forEach { swatch ->
            colour(swatch.color)
            val name = swatch.name.take(ColorSetLibrary.MAX_NAME_LENGTH)
            val length = name.length + 1
            output.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(length).array())
            name.forEach { short(it.code) }
            short(0)
        }
        return output.toByteArray()
    }

    /** A file name for [set] with [extension], without characters file systems refuse. */
    fun fileName(set: NamedColorSet, extension: String): String =
        "${set.name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifBlank { "Color set" }}.$extension"
}

/**
 * CSP's .cls, as in the colour sets CSP ships. Little-endian:
 * `SLCC`, u16 version 0x0100, u32 header length, then the header: u16 length + the set name in the
 * system's legacy code page, u32 0, u16 length + the name in UTF-8. Then u32 4, u32 colour count,
 * u32 length of the colour records, and per colour: u32 record length, R, G, B, A, u32 1 + u16 byte
 * length + UTF-16LE name, or u32 0 when it has no name.
 */
object ClsFormat {
    private val MAGIC = "SLCC".toByteArray(Charsets.US_ASCII)

    fun looksLikeCls(bytes: ByteArray) = bytes.size >= 4 && bytes.copyOf(4).contentEquals(MAGIC)

    fun encode(name: String, swatches: List<ColorSetSwatch>): ByteArray {
        val utf8 = name.toByteArray(Charsets.UTF_8)
        // The legacy slot has no fixed code page; ASCII reads the same in every one.
        val legacy = name.map { if (it.code in 32..126) it else '_' }.joinToString("").toByteArray(Charsets.US_ASCII)
        val header = ByteArrayOutputStream().apply {
            writeShort(legacy.size); write(legacy); writeInt(0); writeShort(utf8.size); write(utf8)
        }.toByteArray()
        val records = ByteArrayOutputStream().apply {
            swatches.forEach { swatch ->
                val label = swatch.name.toByteArray(Charsets.UTF_16LE)
                val c = swatch.color
                val body = ByteArrayOutputStream().apply {
                    write(c ushr 16 and 0xff); write(c ushr 8 and 0xff); write(c and 0xff); write(c ushr 24 and 0xff)
                    if (label.isEmpty()) writeInt(0) else { writeInt(1); writeShort(label.size); write(label) }
                }.toByteArray()
                writeInt(body.size); write(body)
            }
        }.toByteArray()
        return ByteArrayOutputStream().apply {
            write(MAGIC); write(0); write(1)
            writeInt(header.size); write(header)
            writeInt(4); writeInt(swatches.size); writeInt(records.size); write(records)
        }.toByteArray()
    }

    /** The set's name and colours; throws with a reason when the file is not a readable .cls. */
    fun decode(bytes: ByteArray): Pair<String, List<Pair<Int, String>>> {
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(looksLikeCls(bytes) && bytes.size >= 10) { "Not a CSP .cls color set" }
        buffer.position(6)
        val headerLength = buffer.int
        require(headerLength in 0..buffer.remaining()) { "CSP .cls header is truncated" }
        val headerEnd = buffer.position() + headerLength
        val legacyLength = buffer.short.toInt() and 0xffff
        require(legacyLength <= headerEnd - buffer.position()) { "CSP .cls name is truncated" }
        val legacy = ByteArray(legacyLength).also(buffer::get)
        var name = String(legacy, Charsets.US_ASCII)
        if (headerEnd - buffer.position() >= 6) {
            buffer.int
            val utf8Length = buffer.short.toInt() and 0xffff
            if (utf8Length <= headerEnd - buffer.position()) name = String(ByteArray(utf8Length).also(buffer::get), Charsets.UTF_8)
        }
        buffer.position(headerEnd)
        require(buffer.remaining() >= 12) { "CSP .cls color list is missing" }
        val countLength = buffer.int
        require(countLength == 4) { "CSP .cls color list has an unknown layout" }
        val count = buffer.int
        require(count in 0..ColorSetLibrary.MAX_SWATCHES_PER_SET) { "CSP .cls has too many colors" }
        buffer.int // length of the records
        val colours = ArrayList<Pair<Int, String>>(count)
        repeat(count) { index ->
            require(buffer.remaining() >= 4) { "CSP .cls color ${index + 1} is truncated" }
            val length = buffer.int
            require(length in 4..buffer.remaining()) { "CSP .cls color ${index + 1} is truncated" }
            val end = buffer.position() + length
            val r = buffer.get().toInt() and 0xff; val g = buffer.get().toInt() and 0xff
            val b = buffer.get().toInt() and 0xff; val a = buffer.get().toInt() and 0xff
            var label = ""
            if (end - buffer.position() >= 6 && buffer.int != 0) {
                val size = buffer.short.toInt() and 0xffff
                if (size <= end - buffer.position()) label = String(ByteArray(size).also(buffer::get), Charsets.UTF_16LE)
            }
            buffer.position(end)
            colours += ((a shl 24) or (r shl 16) or (g shl 8) or b) to label.take(ColorSetLibrary.MAX_NAME_LENGTH)
        }
        return name to colours
    }

    private fun ByteArrayOutputStream.writeShort(value: Int) { write(value and 0xff); write(value ushr 8 and 0xff) }
    private fun ByteArrayOutputStream.writeInt(value: Int) { writeShort(value and 0xffff); writeShort(value ushr 16 and 0xffff) }
}
