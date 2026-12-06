package app.inkloom.document.clip

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.Adler32
import java.util.zip.Deflater

/**
 * Builds `Offscreen.Attribute` BLOBs (docs/clip-psd-format.md §3.8), the writing side of
 * [ClipOffscreenAttribute.parse]. Colour attributes match the .clip template byte for byte
 * (checked by `ClipTemplateStructureTest`); alpha (mask) attributes are not in the template.
 */
object ClipAttributeWriter {
    private const val BLOCK = ClipOffscreenAttribute.BLOCK
    /** Fully opaque white in the packed R, G, B, A order of .clip. */
    const val OPAQUE_WHITE = 0xFFFFFFFFL

    /** How blocks without data are filled. */
    sealed interface Init {
        /** Empty blocks stay transparent (raster layers, folders, thumbnails). */
        data object None : Init
        /** The paper: every block takes [rgba]; .clip stores no pixels for it. */
        data class Paper(val rgba: Long) : Init
        /** Masks: blocks without data are shown; the writer stores every mask block anyway. */
        data object MaskShown : Init
    }

    fun columns(width: Int) = (width + BLOCK - 1) / BLOCK
    fun rows(height: Int) = (height + BLOCK - 1) / BLOCK

    /**
     * [blockSizes] are the record sizes of a stored chunk, or null for an Offscreen without a
     * chunk (every block recorded as an empty 104-byte record, as .clip stores lower mip levels).
     */
    fun attribute(width: Int, height: Int, kind: ClipPixelKind, init: Init, blockSizes: IntArray? = null): ByteArray {
        require(kind == ClipPixelKind.COLOR || kind == ClipPixelKind.ALPHA) { "Only colour and alpha Offscreens are written" }
        val columns = columns(width); val rows = rows(height)
        val blocks = columns * rows
        require(blockSizes == null || blockSizes.size == blocks)
        val geometry = if (kind == ClipPixelKind.COLOR) COLOR_WORDS else ALPHA_WORDS
        val parameter = section("Parameter") { (listOf(width, height, columns, rows) + geometry).forEach(::writeInt) }
        val initColor = section("InitColor") {
            when (init) {
                Init.None -> listOf(20, 0, 0, 0, 4).forEach(::writeInt)
                // The paper's record carries four extra zero words, as in the template.
                is Init.Paper -> { writeInt(20); writeInt(1); writeInt(init.rgba.toInt()); writeInt(4); writeInt(4); repeat(4) { writeInt(0) } }
                // Unverified against real files: values clipparse measured on .clip masks (1, 0xFFFFFFFF, 0, 4).
                Init.MaskShown -> { writeInt(20); writeInt(1); writeInt(OPAQUE_WHITE.toInt()); writeInt(0); writeInt(4) }
            }
        }
        val sizes = section("BlockSize") {
            writeInt(12); writeInt(blocks); writeInt(4)
            for (i in 0 until blocks) writeInt(blockSizes?.get(i) ?: ClipBlockReader.EMPTY_RECORD)
        }
        return bytes {
            writeInt(16); writeInt(parameter.size); writeInt(initColor.size); writeInt(sizes.size)
            write(parameter); write(initColor); write(sizes)
        }
    }

    /** The .clip packed colour for [argb]: R, G, B, A from the most significant byte. */
    fun rgba(argb: Long): Long = ((argb and 0xFFFFFFL) shl 8) or (argb ushr 24 and 0xFF)

    /**
     * The words after width, height, columns and rows: channel order, channel bytes, image
     * channels, pixel bytes, then the block geometry (VOffscreen column order in ParamScheme).
     */
    private val COLOR_WORDS = listOf(0x21, 1, 4, 5, 65_536, 4, 1024, 1, 256, 65_536, 256, 256, 8, 8, 0, 0)
    /**
     * Unverified against real files: masks per the format notes and clipparse (channel order 1, no image
     * channels, image geometry zero, 256-byte alpha rows); the remaining words copy the colour form.
     */
    private val ALPHA_WORDS = listOf(0x01, 1, 0, 1, 0, 0, 0, 1, 256, 65_536, 256, 256, 8, 8, 0, 0)

    internal fun bytes(block: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()

    internal fun DataOutputStream.name(text: String) { writeInt(text.length); writeChars(text) }

    private fun section(name: String, body: DataOutputStream.() -> Unit): ByteArray = bytes { name(name); body() }
}

/** One mip level's chunk payload, spooled to [file]; [blockSizes] feed its Offscreen attribute. */
class ClipEncodedLevel(val width: Int, val height: Int, val file: File, val blockSizes: IntArray)

/**
 * Writes the block records of one Offscreen chunk (§2.5) to a spool file, one 256 × 256 block at
 * a time: zlib level 1 as .clip uses, BlockStatus 1 for every block, and the Adler-32 checksum .clip
 * stores (over the little-endian length and the zlib bytes; confirmed on the template's blocks).
 */
class ClipLevelWriter(
    private val width: Int,
    private val height: Int,
    private val kind: ClipPixelKind,
    private val file: File,
) : AutoCloseable {
    private val columns = ClipAttributeWriter.columns(width)
    private val rows = ClipAttributeWriter.rows(height)
    private val sizes = IntArray(columns * rows)
    private val checksums = IntArray(columns * rows)
    private val output = DataOutputStream(BufferedOutputStream(FileOutputStream(file), 1 shl 16))
    private val raw = ByteArray(kind.blockBytes)
    private val deflater = Deflater(1)
    private var compressed = ByteArray(1 shl 16)
    private val adler = Adler32()
    private var next = 0
    private var finished = false

    init { require(kind == ClipPixelKind.COLOR || kind == ClipPixelKind.ALPHA) }

    /**
     * Encodes the block row [blockRow] from [strip]: premultiplied ARGB, [stripRows] valid rows of
     * [width] pixels. Pixels outside the level are written transparent (edge blocks are full size).
     * Colour blocks without any visible pixel become empty records; mask blocks are always stored.
     */
    fun writeBlockRow(blockRow: Int, strip: IntArray, stripRows: Int) {
        check(!finished && next == blockRow * columns) { "Block rows must be written in order" }
        for (column in 0 until columns) {
            val any = fill(strip, stripRows, column)
            if (any || kind == ClipPixelKind.ALPHA) writeData(next) else writeEmpty(next)
            next++
        }
    }

    /** Closes the payload with BlockStatus and BlockCheckSum and returns the level. */
    fun finish(): ClipEncodedLevel {
        check(next == columns * rows) { "Every block row must be written" }
        val blocks = columns * rows
        with(ClipAttributeWriter) {
            output.name("BlockStatus"); output.writeInt(12); output.writeInt(blocks); output.writeInt(4)
            repeat(blocks) { output.writeInt(1) }
            output.name("BlockCheckSum"); output.writeInt(12); output.writeInt(blocks); output.writeInt(4)
        }
        checksums.forEach(output::writeInt)
        close()
        return ClipEncodedLevel(width, height, file, sizes.copyOf())
    }

    override fun close() {
        if (finished) return
        finished = true
        deflater.end()
        output.close()
    }

    /** Fills [raw] with the block at [column]; returns whether any pixel has alpha. */
    private fun fill(strip: IntArray, stripRows: Int, column: Int): Boolean {
        val left = column * BLOCK
        val w = minOf(BLOCK, width - left)
        var any = 0
        if (kind == ClipPixelKind.ALPHA) {
            raw.fill(0)
            for (y in 0 until stripRows) {
                val row = y * width + left; val out = y * BLOCK
                for (x in 0 until w) { val a = strip[row + x] ushr 24; raw[out + x] = a.toByte(); any = any or a }
            }
            return any != 0
        }
        raw.fill(0, 0, PLANE)
        // Transparent pixels keep white colour, as in the template's empty thumbnails.
        raw.fill(-1, PLANE, raw.size)
        for (y in 0 until stripRows) {
            val row = y * width + left; val out = y * BLOCK
            for (x in 0 until w) {
                val p = strip[row + x]; val a = p ushr 24
                if (a == 0) continue
                any = 1
                val i = out + x; val c = PLANE + i * 4
                raw[i] = a.toByte()
                raw[c] = straight(p and 255, a).toByte()
                raw[c + 1] = straight(p ushr 8 and 255, a).toByte()
                raw[c + 2] = straight(p ushr 16 and 255, a).toByte()
                raw[c + 3] = 0
            }
        }
        return any != 0
    }

    private fun writeEmpty(index: Int) {
        output.writeInt(ClipBlockReader.EMPTY_RECORD)
        header(index, hasData = false)
        trailer()
        sizes[index] = ClipBlockReader.EMPTY_RECORD
        checksums[index] = 0
    }

    private fun writeData(index: Int) {
        val n = deflate()
        val size = n + ClipBlockReader.EMPTY_RECORD + 8
        output.writeInt(size)
        header(index, hasData = true)
        output.writeInt(n + 4)
        val littleEndian = Integer.reverseBytes(n)
        output.writeInt(littleEndian)
        output.write(compressed, 0, n)
        trailer()
        adler.reset()
        adler.update(byteArrayOf((n and 255).toByte(), (n ushr 8 and 255).toByte(), (n ushr 16 and 255).toByte(), (n ushr 24).toByte()))
        adler.update(compressed, 0, n)
        sizes[index] = size
        checksums[index] = adler.value.toInt()
    }

    private fun header(index: Int, hasData: Boolean) {
        with(ClipAttributeWriter) { output.name(ClipBlockReader.BEGIN) }
        output.writeInt(index); output.writeInt(kind.blockBytes); output.writeInt(BLOCK); output.writeInt(BLOCK)
        output.writeInt(if (hasData) 1 else 0)
    }

    private fun trailer() = with(ClipAttributeWriter) { output.name(ClipBlockReader.END) }

    private fun deflate(): Int {
        deflater.reset()
        deflater.setInput(raw)
        deflater.finish()
        var n = 0
        while (!deflater.finished()) {
            if (n == compressed.size) compressed = compressed.copyOf(compressed.size * 2)
            n += deflater.deflate(compressed, n, compressed.size - n)
        }
        return n
    }

    private companion object {
        const val BLOCK = ClipOffscreenAttribute.BLOCK
        const val PLANE = BLOCK * BLOCK
        fun straight(c: Int, a: Int): Int = if (a == 255) c else minOf(255, (c * 255 + a / 2) / a)
    }
}
