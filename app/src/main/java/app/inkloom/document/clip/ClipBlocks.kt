package app.inkloom.document.clip

import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** How one Offscreen stores a pixel (docs/clip-psd-format.md §2.6). */
enum class ClipPixelKind(val blockBytes: Int) {
    /** Alpha plane, then B, G, R, unused per pixel; straight (not premultiplied) colour. */
    COLOR(327_680),
    /** Alpha plane, then a grey plane. */
    GRAY(131_072),
    /** 1-bit alpha plane, then a 1-bit value plane, 32 bytes a row. */
    MONO(16_384),
    /** One 8-bit plane: layer masks. */
    ALPHA(65_536),
}

/** The parts of `Offscreen.Attribute` the reader needs: geometry, pixel kind and fill colour. */
data class ClipOffscreenAttribute(
    val width: Int,
    val height: Int,
    val columns: Int,
    val rows: Int,
    val kind: ClipPixelKind,
    /** Whether blocks without data take [initColor] instead of staying empty. */
    val initialize: Boolean,
    /** Packed R, G, B, A, most significant byte first (0xFFFFFFFF = opaque white). */
    val initColor: Long,
) {
    val initAlpha: Int get() = (initColor and 0xFF).toInt()
    val initArgb: Int get() = ((initColor and 0xFF) shl 24 or (initColor ushr 8 and 0xFFFFFF)).toInt()

    companion object {
        const val BLOCK = 256
        /** Offscreens may extend past the canvas when a layer was moved; still bounded. */
        const val MAX_SIDE = 32_768
        private const val MAX_ATTRIBUTE_BYTES = 1_048_576

        fun parse(bytes: ByteArray): ClipOffscreenAttribute {
            if (bytes.size < 16 || bytes.size > MAX_ATTRIBUTE_BYTES) corrupt()
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
            if (data.getInt(0) != 16) corrupt()
            val lengths = IntArray(3) { data.getInt(4 + it * 4) }
            var section = 16
            val sections = HashMap<String, Int>()
            for (length in lengths) {
                if (length < 4 || length > bytes.size - section) corrupt()
                val nameLength = data.getInt(section)
                if (nameLength !in 1..32 || 4 + nameLength * 2 > length) corrupt()
                val name = String(bytes, section + 4, nameLength * 2, Charsets.UTF_16BE)
                sections[name] = section + 4 + nameLength * 2
                section += length
            }
            val parameter = sections["Parameter"] ?: corrupt()
            val init = sections["InitColor"] ?: corrupt()
            if (parameter + 32 > bytes.size || init + 12 > bytes.size) corrupt()
            val width = data.getInt(parameter); val height = data.getInt(parameter + 4)
            val columns = data.getInt(parameter + 8); val rows = data.getInt(parameter + 12)
            val mode = data.getInt(parameter + 16); val channelBytes = data.getInt(parameter + 20)
            val pixelBytes = data.getInt(parameter + 28)
            if (width !in 1..MAX_SIDE || height !in 1..MAX_SIDE) corrupt()
            if (columns != (width + BLOCK - 1) / BLOCK || rows != (height + BLOCK - 1) / BLOCK) corrupt()
            if (channelBytes != 1) clipFailure("This Clip Studio file uses an unsupported colour depth.", "此 Clip Studio 文件的色深不受支持。")
            val kind = when {
                mode == 0x21 -> ClipPixelKind.COLOR
                mode == 0x11 && pixelBytes == 2 -> ClipPixelKind.GRAY
                mode == 0x11 && pixelBytes == 1 -> ClipPixelKind.MONO
                mode == 0x01 -> ClipPixelKind.ALPHA
                else -> clipFailure("This Clip Studio file uses an unsupported pixel format.", "此 Clip Studio 文件的像素格式不受支持。")
            }
            val initialize = data.getInt(init + 4) != 0
            val color = data.getInt(init + 8).toLong() and 0xFFFFFFFFL
            return ClipOffscreenAttribute(width, height, columns, rows, kind, initialize, color)
        }

        private fun corrupt(): Nothing = clipFailure("The Clip Studio file's layer data is damaged.", "Clip Studio 文件的图层数据已损坏。")
    }
}

/**
 * Walks the block records of one Offscreen chunk and inflates them one at a time (§2.5), so a
 * layer never needs more than one 256 × 256 block in memory besides its tile surface.
 */
class ClipBlockReader(private val attribute: ClipOffscreenAttribute) {
    private val raw = ByteArray(attribute.kind.blockBytes)
    private var record = ByteArray(4096)
    private val inflater = Inflater()

    /**
     * Calls [visit] for every block that has data with its column, row and decompressed bytes.
     * The array is reused for the next block. Blocks without data are reported with null.
     */
    fun read(file: RandomAccessFile, chunk: ClipExternalChunk, visit: (column: Int, row: Int, raw: ByteArray?) -> Unit) {
        val blocks = attribute.columns * attribute.rows
        val end = chunk.dataOffset + chunk.dataSize
        var offset = chunk.dataOffset
        val seen = BooleanArray(blocks)
        try {
            for (block in 0 until blocks) {
                if (offset + 8 > end) break
                file.seek(offset)
                val size = file.readInt()
                val nameLength = file.readInt()
                // The block list ends where BlockStatus begins (no size prefix there).
                if (nameLength != BEGIN.length) break
                if (size < EMPTY_RECORD || size.toLong() > end - offset || size > attribute.kind.blockBytes * 2 + 4096) corrupt()
                if (record.size < size) record = ByteArray(size)
                file.seek(offset); file.readFully(record, 0, size)
                val data = ByteBuffer.wrap(record, 0, size).order(ByteOrder.BIG_ENDIAN)
                if (String(record, 8, BEGIN.length * 2, Charsets.UTF_16BE) != BEGIN) corrupt()
                var p = 8 + BEGIN.length * 2
                val index = data.getInt(p); val expanded = data.getInt(p + 4)
                val w = data.getInt(p + 8); val h = data.getInt(p + 12); val hasData = data.getInt(p + 16)
                p += 20
                if (index !in 0 until blocks || seen[index] || w != ClipOffscreenAttribute.BLOCK || h != ClipOffscreenAttribute.BLOCK) corrupt()
                seen[index] = true
                val column = index % attribute.columns; val row = index / attribute.columns
                if (hasData == 0) {
                    if (size != EMPTY_RECORD) corrupt()
                    visit(column, row, null)
                } else {
                    if (expanded != raw.size) corrupt()
                    val prefixed = data.getInt(p)
                    val n = Integer.reverseBytes(data.getInt(p + 4)) // the one little-endian field
                    if (n < 0 || prefixed != n + 4 || size != n + EMPTY_RECORD + 8) corrupt()
                    inflate(p + 8, n)
                    visit(column, row, raw)
                    p += 8 + n
                }
                if (data.getInt(size - END.length * 2 - 4) != END.length) corrupt()
                offset += size
            }
        } finally { inflater.reset() }
    }

    fun close() = inflater.end()

    private fun inflate(start: Int, length: Int) {
        inflater.reset()
        inflater.setInput(record, start, length)
        try {
            var filled = 0
            while (filled < raw.size) {
                val n = inflater.inflate(raw, filled, raw.size - filled)
                if (n == 0 && (inflater.finished() || inflater.needsInput() || inflater.needsDictionary())) break
                filled += n
            }
            if (filled != raw.size) corrupt()
        } catch (failure: DataFormatException) {
            clipFailure("The Clip Studio file's layer pixels are damaged.", "Clip Studio 文件的图层像素已损坏。", failure)
        }
    }

    private fun corrupt(): Nothing = clipFailure("The Clip Studio file's layer pixels are damaged.", "Clip Studio 文件的图层像素已损坏。")

    companion object {
        const val BEGIN = "BlockDataBeginChunk"
        const val END = "BlockDataEndChunk"
        /** A record without data: size, name, five words, end name. */
        const val EMPTY_RECORD = 4 + 4 + 38 + 20 + 4 + 34
    }
}

/** Converts decompressed blocks to Inkloom's premultiplied ARGB and 8-bit alpha. */
object ClipPixels {
    private const val PLANE = 65_536

    /**
     * Decodes [raw] of [kind] into premultiplied ARGB, 256 × 256 row-major in [out]. Grey and
     * monochrome become neutral grey. Returns whether any pixel is not transparent.
     */
    fun decodeArgb(kind: ClipPixelKind, raw: ByteArray, out: IntArray): Boolean {
        var any = 0
        when (kind) {
            ClipPixelKind.COLOR -> for (i in 0 until PLANE) {
                val a = raw[i].toInt() and 255
                val c = PLANE + i * 4
                out[i] = if (a == 0) 0 else premultiply(a, raw[c + 2].toInt() and 255, raw[c + 1].toInt() and 255, raw[c].toInt() and 255)
                any = any or a
            }
            ClipPixelKind.GRAY -> for (i in 0 until PLANE) {
                val a = raw[i].toInt() and 255
                val v = raw[PLANE + i].toInt() and 255
                out[i] = if (a == 0) 0 else premultiply(a, v, v, v)
                any = any or a
            }
            // Assumed: most significant bit first; a set value bit is white, a clear one black.
            ClipPixelKind.MONO -> for (i in 0 until PLANE) {
                val a = if (bit(raw, 0, i)) 255 else 0
                val v = if (bit(raw, MONO_PLANE, i)) 255 else 0
                out[i] = if (a == 0) 0 else premultiply(a, v, v, v)
                any = any or a
            }
            ClipPixelKind.ALPHA -> for (i in 0 until PLANE) {
                val a = raw[i].toInt() and 255
                out[i] = a shl 24
                any = any or a
            }
        }
        return any != 0
    }

    /** The 8-bit alpha of each pixel of [raw] (a mask's only plane, or a colour block's alpha). */
    fun decodeAlpha(kind: ClipPixelKind, raw: ByteArray, out: ByteArray) {
        if (kind == ClipPixelKind.MONO) for (i in 0 until PLANE) out[i] = if (bit(raw, 0, i)) -1 else 0
        else System.arraycopy(raw, 0, out, 0, PLANE)
    }

    fun premultiply(a: Int, r: Int, g: Int, b: Int): Int =
        if (a == 255) (255 shl 24) or (r shl 16) or (g shl 8) or b
        else (a shl 24) or (mul(r, a) shl 16) or (mul(g, a) shl 8) or mul(b, a)

    private fun mul(c: Int, a: Int): Int { val t = c * a + 128; return (t + (t shr 8)) shr 8 }

    private const val MONO_PLANE = 8_192
    private fun bit(raw: ByteArray, plane: Int, i: Int): Boolean {
        val x = i and 255; val y = i ushr 8
        return (raw[plane + y * 32 + (x ushr 3)].toInt() shr (7 - (x and 7)) and 1) != 0
    }
}
