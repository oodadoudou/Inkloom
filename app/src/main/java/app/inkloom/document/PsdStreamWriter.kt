package app.inkloom.document

import java.io.*

/**
 * PSD v1 written one layer at a time. Each layer's channels are PackBits-compressed into a
 * temporary spool as its rows arrive, so memory holds one row, never a whole layer; [finish]
 * then writes the header, the layer records, the spooled channels and the merged image.
 * Only a PSD's 2 GB layer-section limit bounds the canvas, not memory.
 */
internal class PsdStreamWriter(private val width: Int, private val height: Int, private val directory: File? = null) : Closeable {
    private data class Entry(val layer: PsdRasterCodec.Layer, val channels: List<Pair<Int, Long>>)
    private val entries = mutableListOf<Entry>()
    private val spool = File.createTempFile("psd-layers-", ".bin", directory)
    private val spoolOut = DataOutputStream(BufferedOutputStream(FileOutputStream(spool), BUFFER))
    private var finished = false

    init { require(width in 1..8192 && height in 1..8192) }

    /**
     * Appends [layer] (geometry and flags; its pixel and mask arrays are ignored). [pixels] fills
     * straight ARGB for row y of the layer's bounds; [mask] fills row y of its mask rectangle.
     */
    fun add(layer: PsdRasterCodec.Layer, pixels: ((Int, IntArray) -> Unit)?, mask: ((Int, ByteArray) -> Unit)?) {
        check(!finished)
        require(entries.size < MAX_LAYERS) { "PSD supports up to $MAX_LAYERS layers" }
        require(layer.width in 0..8192 && layer.height in 0..8192 && layer.maskWidth in 0..8192 && layer.maskHeight in 0..8192)
        val channels = mutableListOf<Pair<Int, Long>>()
        if (layer.section == 0) {
            val source = requireNotNull(pixels) { "A pixel layer needs pixel rows" }
            val argb = IntArray(layer.width)
            val lengths = Planes(4, layer.width, layer.height).use { planes ->
                planes.fill { y, rows ->
                    source(y, argb)
                    for (x in 0 until layer.width) {
                        val p = argb[x]
                        rows[0][x] = (p ushr 24).toByte(); rows[1][x] = (p ushr 16).toByte(); rows[2][x] = (p ushr 8).toByte(); rows[3][x] = p.toByte()
                    }
                }
                planes.writeChannels(spoolOut)
            }
            channels += listOf(-1, 0, 1, 2).zip(lengths)
        }
        if (mask != null) channels += -2 to Planes(1, layer.maskWidth, layer.maskHeight).use { planes ->
            planes.fill { y, rows -> mask(y, rows[0]) }
            planes.writeChannels(spoolOut).single()
        }
        entries += Entry(layer, channels)
    }

    /** Writes the PSD to [output]; [composite] fills straight ARGB for row y of the merged image. */
    fun finish(output: OutputStream, composite: (Int, IntArray) -> Unit) {
        check(!finished); finished = true
        require(entries.isNotEmpty())
        spoolOut.close()
        val records = entries.map(::record)
        val infoLength = 2L + records.sumOf { it.size.toLong() } + spool.length()
        require(infoLength + 8 <= Int.MAX_VALUE) { "PSD layer data exceeds 2 GB; use layered PNG or a smaller size" }
        val out = DataOutputStream(BufferedOutputStream(output, BUFFER))
        out.code("8BPS"); out.writeShort(1); out.write(ByteArray(6)); out.writeShort(4); out.writeInt(height); out.writeInt(width); out.writeShort(8); out.writeShort(3)
        out.writeInt(0); out.writeInt(0)
        out.writeInt((4 + infoLength + infoLength % 2 + 4).toInt()); out.writeInt((infoLength + infoLength % 2).toInt())
        out.writeShort(-entries.size) // negative count declares merged alpha channel
        records.forEach(out::write)
        spool.inputStream().use { it.copyTo(out, BUFFER) }
        if (infoLength % 2 != 0L) out.writeByte(0)
        out.writeInt(0)
        // Merged image: one compression flag, every row count of R, G, B, A, then their rows.
        Planes(4, width, height).use { planes ->
            val argb = IntArray(width)
            planes.fill { y, rows ->
                composite(y, argb)
                for (x in 0 until width) {
                    val p = argb[x]
                    rows[0][x] = (p ushr 16).toByte(); rows[1][x] = (p ushr 8).toByte(); rows[2][x] = p.toByte(); rows[3][x] = (p ushr 24).toByte()
                }
            }
            out.writeShort(1)
            for (p in 0 until 4) planes.counts[p].forEach(out::writeShort)
            for (p in 0 until 4) planes.copyData(p, out)
        }
        out.flush()
    }

    override fun close() {
        runCatching { spoolOut.close() }
        spool.delete()
    }

    private fun record(entry: Entry): ByteArray = bytes { record ->
        val layer = entry.layer; val hasMask = entry.channels.any { it.first == -2 }
        record.writeInt(layer.top); record.writeInt(layer.left); record.writeInt(layer.top + layer.height); record.writeInt(layer.left + layer.width)
        record.writeShort(entry.channels.size)
        entry.channels.forEach { (id, length) -> record.writeShort(id); record.writeInt(length.toInt()) }
        record.code("8BIM"); record.code(layer.blend); record.writeByte(layer.opacity); record.writeByte(if (layer.clipped) 1 else 0)
        record.writeByte(if (layer.visible) 0 else 2); record.writeByte(0)
        val extra = bytes { e ->
            if (!hasMask) e.writeInt(0) else {
                e.writeInt(20)
                e.writeInt(layer.maskTop); e.writeInt(layer.maskLeft); e.writeInt(layer.maskTop + layer.maskHeight); e.writeInt(layer.maskLeft + layer.maskWidth)
                e.writeByte(layer.maskDefault); e.writeByte(if (layer.maskEnabled) 0 else 2); e.writeShort(0)
            }
            e.writeInt(0) // blending ranges
            val name = layer.name.toByteArray(Charsets.ISO_8859_1).take(255).toByteArray()
            e.writeByte(name.size); e.write(name); repeat((4 - (name.size + 1) % 4) % 4) { e.writeByte(0) }
            fun block(key: String, payload: ByteArray) { e.code("8BIM"); e.code(key); e.writeInt(payload.size); e.write(payload); if (payload.size % 2 != 0) e.writeByte(0) }
            block("luni", bytes { u -> u.writeInt(layer.name.length); layer.name.forEach { u.writeChar(it.code) } })
            if (layer.section != 0) block("lsct", bytes { it.writeInt(layer.section) })
        }
        record.writeInt(extra.size); record.write(extra)
    }

    /** [count] byte planes of [planeWidth] × [planeHeight], each row PackBits-compressed into its own temporary file. */
    private inner class Planes(private val count: Int, private val planeWidth: Int, private val planeHeight: Int) : Closeable {
        val counts = Array(count) { IntArray(planeHeight) }
        private val files = List(count) { File.createTempFile("psd-plane-", ".bin", directory) }
        private val streams = files.map { BufferedOutputStream(FileOutputStream(it), BUFFER) }

        fun fill(row: (Int, Array<ByteArray>) -> Unit) {
            val rows = Array(count) { ByteArray(planeWidth) }
            val packed = ByteArray(PackBits.maxEncodedSize(planeWidth))
            for (y in 0 until planeHeight) {
                row(y, rows)
                for (p in 0 until count) {
                    val n = PackBits.encode(rows[p], planeWidth, packed)
                    streams[p].write(packed, 0, n); counts[p][y] = n
                }
            }
            streams.forEach(OutputStream::close)
        }

        /** Each plane as a PSD channel: compression flag, row counts, rows. Returns the channel lengths. */
        fun writeChannels(out: DataOutputStream): List<Long> = (0 until count).map { p ->
            out.writeShort(1); counts[p].forEach(out::writeShort); copyData(p, out)
            2L + 2L * planeHeight + files[p].length()
        }

        fun copyData(plane: Int, out: OutputStream) { files[plane].inputStream().use { it.copyTo(out, BUFFER) } }

        override fun close() {
            streams.forEach { runCatching { it.close() } }
            files.forEach(File::delete)
        }
    }

    private companion object {
        const val BUFFER = 1 shl 16
        const val MAX_LAYERS = 512
        fun DataOutputStream.code(value: String) { require(value.length == 4); write(value.toByteArray(Charsets.US_ASCII)) }
        fun bytes(block: (DataOutputStream) -> Unit) = ByteArrayOutputStream().also { out -> DataOutputStream(out).use(block) }.toByteArray()
    }
}
