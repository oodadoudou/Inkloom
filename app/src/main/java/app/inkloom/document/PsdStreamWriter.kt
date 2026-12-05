package app.inkloom.document

import java.io.*

/**
 * A layered PSD or PSB written one layer at a time. Each layer's channels are PackBits-compressed
 * into a temporary spool as its rows arrive, so memory holds one row, never a whole layer;
 * [finish] then writes the header, the layer records, the spooled channels and the merged image.
 *
 * [format] picks PSD or PSB (8-byte section and channel lengths, 4-byte row counts), RGB or
 * grayscale, and 8 or 16 bits. 16-bit layers go in an `Lr16` block, as Photoshop writes them.
 * Bitmap (1-bit) files have no layers; [PsdBitmapWriter] writes those.
 */
internal class PsdStreamWriter(private val width: Int, private val height: Int, private val directory: File? = null,
                               private val format: PsdFormat = PsdFormat(), private val dpi: Float? = null,
                               /** The ICC profile the layer and merged colours are in, written as resource 1039. */
                               private val profile: ByteArray? = null) : Closeable {
    private data class Entry(val layer: PsdRasterCodec.Layer, val channels: List<Pair<Int, Long>>)
    private val entries = mutableListOf<Entry>()
    private val spool = File.createTempFile("psd-layers-", ".bin", directory)
    private val spoolOut = DataOutputStream(BufferedOutputStream(FileOutputStream(spool), PsdPlanes.BUFFER))
    private var finished = false

    init {
        require(format.mode != PsdColorMode.BITMAP) { "Bitmap PSDs are flat" }
        require(width in 1..format.maxSide && height in 1..format.maxSide) { "${if (format.large) "PSB" else "PSD"} supports up to ${format.maxSide} px a side" }
    }

    /** [add] with 8-bit straight ARGB rows. */
    fun add(layer: PsdRasterCodec.Layer, pixels: ((Int, IntArray) -> Unit)?, mask: ((Int, ByteArray) -> Unit)?) =
        addLayer(layer, pixels?.let(PsdRows::Argb8), mask)

    /**
     * Appends [layer] (geometry and flags; its pixel and mask arrays are ignored). [pixels] fills
     * row y of the layer's bounds; [mask] fills 8-bit row y of its mask rectangle.
     */
    fun addLayer(layer: PsdRasterCodec.Layer, pixels: PsdRows?, mask: ((Int, ByteArray) -> Unit)?) {
        check(!finished)
        require(entries.size < MAX_LAYERS) { "PSD supports up to $MAX_LAYERS layers" }
        val side = format.maxSide
        require(layer.width in 0..side && layer.height in 0..side && layer.maskWidth in 0..side && layer.maskHeight in 0..side)
        val channels = mutableListOf<Pair<Int, Long>>()
        val adjustment = layer.adjustment?.let { requireNotNull(PsdAdjustment.encode(it)) { "PSD carries curves and levels adjustments only" } }
        if (adjustment != null) {
            // As CSP writes its corrections: no bounds, every channel empty (raw, no rows), a mask that defaults to white.
            require(layer.width == 0 && layer.height == 0 && layer.section == 0)
            val ids = listOf(-1) + (0 until format.mode.colorChannels) + (if (mask == null) listOf(-2) else emptyList())
            ids.forEach { id -> spoolOut.writeShort(0); channels += id to 2L }
        } else if (layer.section == 0) {
            val source = requireNotNull(pixels) { "A pixel layer needs pixel rows" }
            val samples = PsdSamples(layer.width, format)
            val lengths = PsdPlanes(samples.channelCount, format.rowBytes(layer.width), layer.height, format, directory).use { planes ->
                planes.fill { y, rows -> samples.fill(source, y, rows, alphaIndex = 0) }
                planes.writeChannels(spoolOut)
            }
            channels += (listOf(-1) + (0 until format.mode.colorChannels)).zip(lengths)
        }
        if (mask != null) channels += -2 to PsdPlanes(1, format.rowBytes(layer.maskWidth), layer.maskHeight, format, directory).use { planes ->
            val line = ByteArray(layer.maskWidth)
            planes.fill { y, rows -> mask(y, line); PsdSamples.maskRow(line, rows[0], layer.maskWidth, format.depth) }
            planes.writeChannels(spoolOut).single()
        }
        entries += Entry(layer, channels)
    }

    /** Writes the file to [output]; [composite] fills 8-bit straight ARGB for row y of the merged image. */
    fun finish(output: OutputStream, composite: (Int, IntArray) -> Unit) = finish(output, PsdRows.Argb8(composite))

    /** Writes the file to [output]; [composite] fills row y of the merged image. */
    fun finish(output: OutputStream, composite: PsdRows) {
        check(!finished); finished = true
        require(entries.isNotEmpty())
        spoolOut.close()
        val records = entries.map(::record)
        val info = 2L + records.sumOf { it.size.toLong() } + spool.length()
        val padded = info + (4 - info % 4) % 4
        val deep = format.depth == 16
        // 8-bit: layer info length and info, global mask info. 16-bit: empty layer info, global mask info, Lr16 block.
        val section = format.lengthBytes() + (if (deep) 0 else padded) + 4 + (if (deep) 8 + format.lengthBytes() + padded else 0)
        val out = DataOutputStream(BufferedOutputStream(output, PsdPlanes.BUFFER))
        writeHeader(out, format, width, height, format.mode.colorChannels + 1, dpi, profile)
        format.writeLength(out, section)
        if (deep) {
            format.writeLength(out, 0); out.writeInt(0)
            out.code("8BIM"); out.code("Lr16"); format.writeLength(out, padded)
            writeInfo(out, records, padded - info)
        } else {
            format.writeLength(out, padded); writeInfo(out, records, padded - info); out.writeInt(0)
        }
        val samples = PsdSamples(width, format)
        PsdPlanes(samples.channelCount, format.rowBytes(width), height, format, directory).use { planes ->
            planes.fill { y, rows -> samples.fill(composite, y, rows, alphaIndex = samples.channelCount - 1) }
            planes.writeImage(out)
        }
        out.flush()
    }

    override fun close() {
        runCatching { spoolOut.close() }
        spool.delete()
    }

    private fun writeInfo(out: DataOutputStream, records: List<ByteArray>, padding: Long) {
        out.writeShort(-entries.size) // a negative count declares the merged image's alpha channel
        records.forEach(out::write)
        spool.inputStream().use { it.copyTo(out, PsdPlanes.BUFFER) }
        repeat(padding.toInt()) { out.writeByte(0) }
    }

    private fun record(entry: Entry): ByteArray = bytes { record ->
        val layer = entry.layer; val hasMask = entry.channels.any { it.first == -2 }
        record.writeInt(layer.top); record.writeInt(layer.left); record.writeInt(layer.top + layer.height); record.writeInt(layer.left + layer.width)
        record.writeShort(entry.channels.size)
        entry.channels.forEach { (id, length) -> record.writeShort(id); format.writeLength(record, length) }
        record.code("8BIM"); record.code(layer.blend); record.writeByte(layer.opacity); record.writeByte(if (layer.clipped) 1 else 0)
        record.writeByte(flags(layer)); record.writeByte(0)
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
            layer.adjustment?.let(PsdAdjustment::encode)?.let { (key, payload) -> block(key, payload) }
            block("luni", bytes { u -> u.writeInt(layer.name.length); layer.name.forEach { u.writeChar(it.code) } })
            // A folder record repeats its blend key, "pass" included, after the type.
            if (layer.section != 0) block("lsct", bytes { it.writeInt(layer.section); if (layer.section != 3) { it.code("8BIM"); it.code(layer.blend) } })
            if (layer.locked || layer.alphaLock) block("lspf", bytes { it.writeInt((if (layer.locked) LOCK_ALL else 0) or (if (layer.alphaLock) 1 else 0)) })
            if (!layer.transparencyShapes) block("tsly", byteArrayOf(0, 0, 0, 0))
            // Sheet colour: the label index then three reserved shorts, as Photoshop writes it.
            if (layer.colorLabel != 0) block("lclr", bytes { it.writeShort(layer.colorLabel); repeat(3) { _ -> it.writeShort(0) } })
        }
        record.writeInt(extra.size); record.write(extra)
    }

    /** Bit 0 transparency protected, bit 1 hidden; groups and dividers also set bits 3 and 4 (no pixel data), as Photoshop does. */
    private fun flags(layer: PsdRasterCodec.Layer): Int =
        (if (layer.alphaLock) 1 else 0) or (if (layer.visible) 0 else 2) or (if (layer.section != 0) 0x18 else 0)

    internal companion object {
        /** Photoshop's own limit; a folder takes two entries (its start and its end). */
        const val MAX_LAYERS = 8000
        /** `lspf` value Photoshop writes for "lock all". */
        const val LOCK_ALL = 0x80000000.toInt()
        fun DataOutputStream.code(value: String) { require(value.length == 4); write(value.toByteArray(Charsets.US_ASCII)) }
        fun bytes(block: (DataOutputStream) -> Unit) = ByteArrayOutputStream().also { out -> DataOutputStream(out).use(block) }.toByteArray()
        fun PsdFormat.lengthBytes(): Long = if (large) 8L else 4L

        /** Signature, version, channels, size, depth and mode; empty colour data; the resolution resource. */
        fun writeHeader(out: DataOutputStream, format: PsdFormat, width: Int, height: Int, channels: Int, dpi: Float?, profile: ByteArray? = null) {
            out.code("8BPS"); out.writeShort(format.version); out.write(ByteArray(6)); out.writeShort(channels)
            out.writeInt(height); out.writeInt(width); out.writeShort(format.depth); out.writeShort(format.mode.code)
            out.writeInt(0)
            val resources = (dpi?.takeIf { it.isFinite() && it > 0f }?.let(PsdResolution::resource) ?: ByteArray(0)) +
                (profile?.let(PsdIccProfile::resource) ?: ByteArray(0))
            out.writeInt(resources.size); out.write(resources)
        }
    }
}

/** Photoshop Bitmap mode: one flat 1-bit image, black where the pixel is dark, PackBits rows. */
internal object PsdBitmapWriter {
    /** [rows] fills straight ARGB; transparency counts as white paper. */
    fun write(output: OutputStream, width: Int, height: Int, large: Boolean, dpi: Float?, directory: File?, rows: (Int, IntArray) -> Unit) {
        val format = PsdFormat(large, 1, PsdColorMode.BITMAP)
        require(width in 1..format.maxSide && height in 1..format.maxSide)
        val out = DataOutputStream(BufferedOutputStream(output, PsdPlanes.BUFFER))
        PsdStreamWriter.writeHeader(out, format, width, height, 1, dpi)
        format.writeLength(out, 0)
        val argb = IntArray(width)
        PsdPlanes(1, format.rowBytes(width), height, format, directory).use { planes ->
            planes.fill { y, plane -> rows(y, argb); packBits(argb, plane[0]) }
            planes.writeImage(out)
        }
        out.flush()
    }

    /** Eight pixels a byte, most significant first; 1 is black. */
    fun packBits(argb: IntArray, target: ByteArray) {
        target.fill(0)
        for (x in argb.indices) if (ExportColorConversion.isDark(argb[x])) target[x / 8] = (target[x / 8].toInt() or (0x80 ushr (x % 8))).toByte()
    }
}

/** Photoshop's ICC profile resource (ID 1039): the profile the document's colours are in. */
internal object PsdIccProfile {
    const val ID = 0x040F

    fun resource(profile: ByteArray): ByteArray = java.io.ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            out.write("8BIM".toByteArray(Charsets.US_ASCII)); out.writeShort(ID); out.writeShort(0) // empty, padded name
            out.writeInt(profile.size); out.write(profile)
            if (profile.size % 2 == 1) out.write(0)
        }
    }.toByteArray()
}

/**
 * A flat CMYK Photoshop file: one merged image, C, M, Y and K planes stored as Photoshop keeps
 * them (255 is no ink), raw, with the printer profile as resource 1039.
 */
internal object PsdCmykWriter {
    /** [rows] fills four ink bytes a pixel (0 none, 255 full) for row y. */
    fun write(output: java.io.OutputStream, width: Int, height: Int, large: Boolean, dpi: Float?, profile: ByteArray?,
        directory: File?, rows: (Int, ByteArray) -> Unit) {
        val format = PsdFormat(large, 8, PsdColorMode.CMYK)
        require(width in 1..format.maxSide && height in 1..format.maxSide)
        val out = DataOutputStream(BufferedOutputStream(output, PsdPlanes.BUFFER))
        PsdStreamWriter.writeHeader(out, format, width, height, 4, dpi, profile)
        format.writeLength(out, 0)
        out.writeShort(0)
        // Planes are written one after another, so each is spooled while the rows are read once.
        val spools = List(3) { File.createTempFile("psd-cmyk-", ".bin", directory) }
        try {
            val streams = spools.map { DataOutputStream(BufferedOutputStream(FileOutputStream(it), PsdPlanes.BUFFER)) }
            val inks = ByteArray(width * 4); val plane = ByteArray(width)
            streams.use { _ ->
                for (y in 0 until height) {
                    rows(y, inks)
                    for (c in 0 until 4) {
                        for (x in 0 until width) plane[x] = (255 - (inks[x * 4 + c].toInt() and 255)).toByte()
                        if (c == 0) out.write(plane) else streams[c - 1].write(plane)
                    }
                }
            }
            spools.forEach { file -> file.inputStream().use { it.copyTo(out) } }
            out.flush()
        } finally { spools.forEach(File::delete) }
    }

    private inline fun <T> List<java.io.Closeable>.use(block: (List<java.io.Closeable>) -> T): T = try { block(this) } finally { forEach { it.close() } }
}
