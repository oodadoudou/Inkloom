package app.inkloom.document

import java.io.RandomAccessFile
import kotlin.math.abs

/**
 * Reads PSD and PSB: RGB, CMYK, grayscale or bitmap, 1, 8 or 16 bits, layers in the layer info or in
 * an `Lr16` block. Samples become 8-bit straight ARGB; grey and bitmap become neutral RGB.
 * Canvases stay within Inkloom's 8192 px. Records come back in standard bottom-to-top order ([PsdLayerOrder]).
 */
internal class PsdReader(private val input: RandomAccessFile) {
    private data class Channel(val id: Int, val length: Long)
    private data class Record(val layer: PsdRasterCodec.Layer, val channels: List<Channel>)
    private lateinit var format: PsdFormat
    /** The file's ICC profile (resource 1039), when it has one. */
    private var profile: ByteArray? = null
    private var width = 0
    private var height = 0

    fun read(): PsdRasterCodec.Image {
        require(code() == "8BPS") { "Not a Photoshop file" }
        val version = input.readUnsignedShort(); require(version in 1..2) { "Unknown Photoshop version $version" }
        input.skipBytes(6)
        val channels = input.readUnsignedShort(); height = input.readInt(); width = input.readInt()
        val depth = input.readUnsignedShort(); val modeCode = input.readUnsignedShort()
        val mode = PsdColorMode.entries.firstOrNull { it.code == modeCode }
        require(mode != null && (if (mode == PsdColorMode.BITMAP) depth == 1 else depth == 8 || depth == 16)) {
            "PSD requires RGB, CMYK, grayscale or bitmap at 1, 8 or 16 bits" }
        require(width in 1..8192 && height in 1..8192) { "Photoshop files over 8192 px a side cannot be opened" }
        require(channels in mode.colorChannels..56) { "Invalid PSD channel count" }
        format = PsdFormat(version == 2, depth, mode)
        skip(size4())
        val dpi = readResolution(size4())
        val sectionLength = length(); val sectionEnd = input.filePointer + sectionLength
        // A CMYK file keeps its layers with their inks; the caller converts them to RGB through its profile.
        val cmyk = mode == PsdColorMode.CMYK
        val records = if (sectionLength > 0) readLayerSection(sectionEnd) else emptyList()
        if (records.isEmpty()) {
            input.seek(sectionEnd)
            val inks = if (cmyk) ByteArray(width * height * 4) else null
            val merged = readMerged(channels, inks)
            return PsdRasterCodec.Image(width, height, listOf(merged.copy(inks = inks)), dpi, profile, inks)
        }
        val warning = if (mergedImageComplete(sectionEnd, channels)) null else MERGED_IMAGE_CUT
        return PsdRasterCodec.Image(width, height, records.map(Record::layer), dpi, profile, warning = warning)
    }

    /** True when the merged image after the layers is all there, as Photoshop checks on opening. */
    private fun mergedImageComplete(sectionEnd: Long, channels: Int): Boolean = runCatching {
        val total = input.length()
        if (sectionEnd + 2 > total) return@runCatching false
        input.seek(sectionEnd)
        val rows = height.toLong() * channels
        val needed = when (input.readUnsignedShort()) {
            0 -> rows * format.rowBytes(width)
            1 -> {
                val countBytes = rows * (if (format.large) 4 else 2)
                if (input.filePointer + countBytes > total) return@runCatching false
                // Read in one go: a 16-bit count per row would be thousands of small reads.
                val counts = java.nio.ByteBuffer.wrap(ByteArray(countBytes.toInt()).also(input::readFully))
                countBytes + (0 until rows).sumOf { if (format.large) counts.int.toLong() and 0xffffffffL else counts.short.toLong() and 0xffffL }
            }
            else -> return@runCatching true // ZIP merged images are not Photoshop's; the layers decide.
        }
        sectionEnd + 2 + needed <= total
    }.getOrDefault(false)

    private fun readLayerSection(sectionEnd: Long): List<Record> {
        val infoLength = length(); val infoEnd = input.filePointer + infoLength
        require(infoEnd <= sectionEnd) { "Truncated PSD layer section" }
        var records = if (infoLength > 0) readLayerInfo(infoEnd) else emptyList()
        input.seek(infoEnd)
        if (input.filePointer + 4 <= sectionEnd) skip(size4()) // global layer mask
        // 16-bit layers live in an Lr16 block after the global mask, as Photoshop writes them.
        while (records.isEmpty() && alignToSignature(sectionEnd)) {
            input.skipBytes(4); val key = code()
            val length = if (format.large && key in LARGE_KEYS) input.readLong() else size4()
            val end = input.filePointer + length; require(end <= sectionEnd) { "Truncated PSD block $key" }
            require(key != "Lr32") { "32-bit Photoshop files are unsupported" }
            if (key == "Lr16") records = readLayerInfo(end)
            input.seek(end)
        }
        return records
    }

    private fun readLayerInfo(infoEnd: Long): List<Record> {
        val count = abs(input.readShort().toInt())
        require(count in 1..PsdStreamWriter.MAX_LAYERS) { "The Photoshop file has more than ${PsdStreamWriter.MAX_LAYERS} layers" }
        val records = List(count) { readRecord(infoEnd) }
        val read = records.map { record -> record.copy(layer = readChannels(record, infoEnd)) }
        val layers = PsdLayerOrder.standard(read.map(Record::layer), width, height)
        return layers.map { Record(it, emptyList()) }
    }

    private fun readRecord(infoEnd: Long): Record {
        val top = input.readInt(); val left = input.readInt(); val bottom = input.readInt(); val right = input.readInt()
        val w = right - left; val h = bottom - top
        require(w in 0..8192 && h in 0..8192 && w.toLong() * h <= 67_108_864L) { "PSD layer is too large" }
        val channelCount = input.readUnsignedShort(); require(channelCount in 0..56) { "Invalid PSD channel count" }
        // Real user masks (-3) and spot channels are kept in the record so their data is skipped, not read.
        val channels = List(channelCount) { Channel(input.readShort().toInt(), length()) }
        require(code() == "8BIM"); var blend = code(); val opacity = input.readUnsignedByte(); val clip = input.readUnsignedByte(); val flags = input.readUnsignedByte(); input.readByte()
        val extraLength = size4(); val extraEnd = input.filePointer + extraLength; require(extraEnd <= infoEnd)
        val maskLength = size4(); val maskEnd = input.filePointer + maskLength
        var mt = top; var ml = left; var mw = w; var mh = h; var md = 255; var me = true
        if (maskLength > 0) {
            require(maskLength >= 20); mt = input.readInt(); ml = input.readInt(); mh = input.readInt() - mt; mw = input.readInt() - ml
            require(mw in 0..8192 && mh in 0..8192); md = input.readUnsignedByte(); val mf = input.readUnsignedByte()
            require(mf and 24 == 0) { "PSD mask parameters / real masks are unsupported" }
            if (mf and 1 != 0) { mt += top; ml += left }; me = mf and 2 == 0
            require(mf and 4 == 0) { "Inverted PSD masks must be applied before import" }
        }
        input.seek(maskEnd); skip(size4())
        val nameLength = input.readUnsignedByte(); var name = ByteArray(nameLength).also(input::readFully).toString(Charsets.ISO_8859_1)
        input.skipBytes((4 - (nameLength + 1) % 4) % 4); var section = 0; var lock = 0; var shapes = true; var label = 0
        var adjustment: LayerAdjustment? = null
        while (input.filePointer + 12 <= extraEnd) {
            val signature = code(); require(signature == "8BIM" || signature == "8B64"); val key = code()
            val length = if (format.large && key in LARGE_KEYS) input.readLong() else size4(); val end = input.filePointer + length
            require(end <= extraEnd) { "Truncated PSD layer block $key" }
            // Curves and levels (CSP's corrections) become adjustments; other blocks (effects, text, smart objects, other
            // adjustments) are skipped and their stored pixels import as a raster.
            when (key) {
                "luni" -> { val units = input.readInt(); require(units in 0..16384 && units * 2L <= length - 4); name = CharArray(units) { input.readChar() }.concatToString() }
                "lsct", "lsdk" -> { section = input.readInt(); if (length >= 12) { require(code() == "8BIM"); blend = code() } }
                "lspf" -> if (length >= 4) lock = input.readInt()
                "tsly" -> if (length >= 1) shapes = input.readUnsignedByte() != 0
                "lclr" -> if (length >= 2) label = input.readUnsignedShort()
                in PsdAdjustment.KEYS -> if (length <= MAX_ADJUSTMENT) adjustment = PsdAdjustment.decode(key, ByteArray(length.toInt()).also(input::readFully))
            }
            input.seek(end + length % 2)
        }
        input.seek(extraEnd)
        return Record(PsdRasterCodec.Layer(name, top, left, w, h, blend, opacity, flags and 2 == 0, clip != 0, section,
            maskTop = mt, maskLeft = ml, maskWidth = mw, maskHeight = mh, maskDefault = md, maskEnabled = me,
            locked = lock and (PsdStreamWriter.LOCK_ALL or 2) != 0, alphaLock = flags and 1 != 0 || lock and 1 != 0, transparencyShapes = shapes,
            colorLabel = label.takeIf { it in PsdRasterCodec.LABELS.indices } ?: 0, adjustment = adjustment), channels)
    }

    private fun readChannels(record: Record, infoEnd: Long): PsdRasterCodec.Layer {
        val layer = record.layer
        val readable = listOf(-2, -1) + (0 until format.mode.colorChannels)
        val pixels = IntArray(layer.width * layer.height) { -0x1000000 }; var mask: ByteArray? = null
        val inks = if (format.mode == PsdColorMode.CMYK) ByteArray(layer.width * layer.height * 4) else null
        record.channels.forEach { channel ->
            val end = input.filePointer + channel.length; require(end <= infoEnd)
            if (channel.id !in readable) { input.seek(end); return@forEach }
            val isMask = channel.id == -2
            val w = if (isMask) layer.maskWidth else layer.width; val h = if (isMask) layer.maskHeight else layer.height
            val target = if (isMask) ByteArray(w * h).also { mask = it } else null
            readChannelRows(w, h, end) { y, samples ->
                when {
                    target != null -> samples.copyInto(target, y * w, 0, w)
                    // Photoshop keeps CMYK as 255 for no ink.
                    inks != null && channel.id >= 0 -> for (x in 0 until w) inks[(y * w + x) * 4 + channel.id] = (255 - (samples[x].toInt() and 255)).toByte()
                    else -> store(pixels, y * w, samples, w, channel.id)
                }
            }
            require(input.filePointer == end) { "PSD channel byte count mismatch" }
        }
        if (inks != null) for (p in pixels.indices) pixels[p] = (pixels[p] and -0x1000000) or (CmykInks.plainRgb(inks, p * 4) and 0xFFFFFF)
        return layer.copy(pixels = pixels, mask = mask, inks = inks)
    }

    /** One channel of [w] × [h]: raw, PackBits or ZIP rows, as 8-bit samples a row at a time. */
    private fun readChannelRows(w: Int, h: Int, end: Long, row: (Int, ByteArray) -> Unit) {
        val compression = input.readUnsignedShort(); require(compression in 0..3) { "Unknown PSD channel compression $compression" }
        val rowBytes = format.rowBytes(w)
        val counts = if (compression == 1) IntArray(h) { rowCount() } else null
        val zipped = if (compression >= 2) PsdRasterCodec.inflateChannel(ByteArray((end - input.filePointer).toInt()).also(input::readFully),
            rowBytes, h, predicted = compression == 3, sampleBytes = format.bytesPerSample) else null
        val bytes = ByteArray(rowBytes); val samples = ByteArray(w)
        for (y in 0 until h) {
            when {
                zipped != null -> zipped.copyInto(bytes, 0, y * rowBytes, y * rowBytes + rowBytes)
                counts == null -> input.readFully(bytes)
                else -> PsdRasterCodec.decodePackBits(ByteArray(counts[y]).also(input::readFully), bytes)
            }
            toSamples(bytes, samples, w); row(y, samples)
        }
    }

    private fun toSamples(bytes: ByteArray, samples: ByteArray, w: Int) = when (format.depth) {
        16 -> for (x in 0 until w) samples[x] = PsdSamples.to8((bytes[x * 2].toInt() and 255 shl 8) or (bytes[x * 2 + 1].toInt() and 255)).toByte()
        1 -> for (x in 0 until w) samples[x] = if (bytes[x / 8].toInt() and (0x80 ushr (x % 8)) != 0) 0 else -1
        else -> bytes.copyInto(samples, 0, 0, w)
    }

    private fun store(pixels: IntArray, offset: Int, samples: ByteArray, w: Int, id: Int) {
        val shifts = when {
            id == -1 -> intArrayOf(24)
            format.mode == PsdColorMode.RGB -> intArrayOf(16 - 8 * id)
            else -> intArrayOf(16, 8, 0) // grey and bitmap fill all three colours
        }
        var clear = 0; shifts.forEach { clear = clear or (255 shl it) }
        for (x in 0 until w) {
            val v = samples[x].toInt() and 255; var p = pixels[offset + x] and clear.inv()
            shifts.forEach { p = p or (v shl it) }
            pixels[offset + x] = p
        }
    }

    /** The merged image as one layer, for files saved without layers (and every bitmap file). */
    /** [inks], for a CMYK file: the merged C, M, Y, K as ink (PSD stores 255 as no ink). */
    private fun readMerged(channels: Int, inks: ByteArray? = null): PsdRasterCodec.Layer {
        val compression = input.readUnsignedShort(); require(compression in 0..1) { "Unsupported PSD image compression $compression" }
        val counts = if (compression == 1) IntArray(height * channels) { rowCount() } else null
        val pixels = IntArray(width * height) { -0x1000000 }
        val bytes = ByteArray(format.rowBytes(width)); val samples = ByteArray(width)
        val used = minOf(channels, format.mode.colorChannels + 1)
        for (c in 0 until used) for (y in 0 until height) {
            if (counts == null) input.readFully(bytes) else PsdRasterCodec.decodePackBits(ByteArray(counts[c * height + y]).also(input::readFully), bytes)
            toSamples(bytes, samples, width)
            if (inks != null && c < 4) for (x in 0 until width) inks[(y * width + x) * 4 + c] = (255 - (samples[x].toInt() and 255)).toByte()
            else store(pixels, y * width, samples, width, if (c == format.mode.colorChannels) -1 else c)
        }
        if (inks != null) for (p in pixels.indices) pixels[p] = (pixels[p] and -0x1000000) or (CmykInks.plainRgb(inks, p * 4) and 0xFFFFFF)
        return PsdRasterCodec.Layer("Composite", width = width, height = height, pixels = pixels)
    }

    private fun readResolution(length: Long): Float {
        val end = input.filePointer + length; var dpi = 72f
        while (input.filePointer + 12 <= end) {
            if (code() != "8BIM") break
            val id = input.readUnsignedShort(); val nameLength = input.readUnsignedByte(); input.skipBytes(nameLength + (nameLength + 1) % 2)
            val size = size4(); val next = input.filePointer + size + size % 2
            if (id == PsdResolution.ID && size >= 16) input.readInt().takeIf { it > 0 }?.let { dpi = it / 65536f }
            if (id == PsdIccProfile.ID && size in 128L..16L * 1024 * 1024) profile = ByteArray(size.toInt()).also(input::readFully)
            input.seek(next)
        }
        input.seek(end); return dpi
    }

    /** Moves to the next block signature within 3 padding bytes; false at the section's end. */
    private fun alignToSignature(end: Long): Boolean {
        repeat(4) {
            if (input.filePointer + 12 > end) return false
            val at = input.filePointer; val signature = code(); input.seek(at)
            if (signature == "8BIM" || signature == "8B64") return true
            input.seek(at + 1)
        }
        return false
    }

    private fun code() = ByteArray(4).also(input::readFully).toString(Charsets.US_ASCII)
    private fun size4(): Long = (input.readInt().toLong() and 0xffffffffL).also { require(it <= input.length() - input.filePointer) { "Truncated PSD section" } }
    private fun length(): Long = (if (format.large) input.readLong() else input.readInt().toLong() and 0xffffffffL)
        .also { require(it in 0..input.length() - input.filePointer) { "Truncated PSD section" } }
    private fun rowCount(): Int = if (format.large) input.readInt() else input.readUnsignedShort()
    private fun skip(length: Long) = input.seek(input.filePointer + length)

    private companion object {
        const val MAX_ADJUSTMENT = 65_536L
        /** Blocks whose length is 8 bytes in PSB. */
        val LARGE_KEYS = setOf("LMsk", "Lr16", "Lr32", "Layr", "Mt16", "Mt32", "Mtrn", "Alph", "FMsk", "lnk2", "FEid", "FXid", "PxSD")
    }
}

private val MERGED_IMAGE_CUT = ImportWarning(
    "This Photoshop file is truncated: its layers opened, but its merged image is incomplete.",
    "此 Photoshop 文件不完整：图层已打开，但合并图像缺失。")
