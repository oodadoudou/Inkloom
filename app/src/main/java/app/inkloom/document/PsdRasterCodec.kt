package app.inkloom.document

import java.io.*
import kotlin.math.abs

/** PSD v1, 8-bit RGB raster layers/groups, standard blend keys, clipping and user masks.
 * Raw, PackBits and ZIP channels are read; channels are written PackBits-compressed. Smart objects, text, effects and adjustments are rejected.
 */
object PsdRasterCodec {
    data class Layer(val name: String, val top: Int = 0, val left: Int = 0, val width: Int = 0, val height: Int = 0,
        val blend: String = "norm", val opacity: Int = 255, val visible: Boolean = true, val clipped: Boolean = false,
        val section: Int = 0, val pixels: IntArray = IntArray(0), val mask: ByteArray? = null,
        val maskTop: Int = top, val maskLeft: Int = left, val maskWidth: Int = width, val maskHeight: Int = height,
        val maskDefault: Int = 255, val maskEnabled: Boolean = true)
    data class Image(val width: Int, val height: Int, val layers: List<Layer>)
    private data class Channel(val id: Int, val length: Long)
    private data class Record(val layer: Layer, val channels: List<Channel>)
    private val allowed = setOf("luni", "lsct", "lsdk", "lyid", "clbl", "infx", "knko", "lspf", "lclr", "fxrp", "shmd", "lnsr", "lyvr", "tsly")
    private fun RandomAccessFile.code() = ByteArray(4).also(::readFully).toString(Charsets.US_ASCII)

    /** Writes [layers] from their pixel arrays, PackBits-compressed; [row] fills the merged image. */
    fun write(output: OutputStream, width: Int, height: Int, layers: List<Layer>, row: (Int, IntArray) -> Unit) {
        require(width in 1..8192 && height in 1..8192 && layers.size in 1..512)
        PsdStreamWriter(width, height).use { psd ->
            layers.forEach { layer ->
                require(layer.width >= 0 && layer.height >= 0 && layer.width.toLong()*layer.height <= 67_108_864L)
                require(layer.pixels.size == layer.width*layer.height)
                val pixels: ((Int, IntArray) -> Unit)? = if(layer.section == 0) { y, line -> layer.pixels.copyInto(line, 0, y*layer.width, (y+1)*layer.width) } else null
                val mask: ((Int, ByteArray) -> Unit)? = layer.mask?.let { alpha ->
                    require(alpha.size == layer.maskWidth*layer.maskHeight)
                    val rows: (Int, ByteArray) -> Unit = { y, line -> alpha.copyInto(line, 0, y*layer.maskWidth, (y+1)*layer.maskWidth) }
                    rows
                }
                psd.add(layer, pixels, mask)
            }
            psd.finish(output, row)
        }
    }

    fun read(file: File): Image = RandomAccessFile(file, "r").use { input ->
        fun size(): Long = input.readInt().toLong().and(0xffffffffL).also { require(it <= input.length()-input.filePointer) { "Truncated PSD section" } }
        fun skipSection() { val length = size(); input.seek(input.filePointer+length) }
        require(input.code() == "8BPS" && input.readUnsignedShort() == 1) { "PSD v1 required; PSB is unsupported" }
        input.skipBytes(6); val compositeChannels = input.readUnsignedShort(); val h = input.readInt(); val w = input.readInt()
        require(w in 1..8192 && h in 1..8192 && compositeChannels in 3..4 && input.readUnsignedShort() == 8 && input.readUnsignedShort() == 3) { "PSD requires 8-bit RGB, up to 8192 pixels" }
        skipSection(); skipSection(); val layerSection = size(); val sectionEnd = input.filePointer + layerSection
        val records = mutableListOf<Record>()
        if(layerSection > 0) {
            val info = size(); val infoEnd = input.filePointer+info; require(infoEnd <= sectionEnd)
            if(info > 0) {
                val count = abs(input.readShort().toInt()); require(count in 1..512)
                repeat(count) {
                    val top = input.readInt(); val left = input.readInt(); val bottom = input.readInt(); val right = input.readInt()
                    val width = right-left; val height = bottom-top
                    require(width in 0..8192 && height in 0..8192 && width.toLong()*height <= 67_108_864L)
                    val channelCount = input.readUnsignedShort(); require(channelCount in 0..5)
                    val channels = List(channelCount) { Channel(input.readShort().toInt(), size()) }
                    require(channels.all { it.id in listOf(-2, -1, 0, 1, 2) }) { "PSD spot / extra mask channels are unsupported" }
                    require(input.code() == "8BIM"); var blend = input.code(); val opacity = input.readUnsignedByte(); val clip = input.readUnsignedByte(); val flags = input.readUnsignedByte(); input.readByte()
                    val extraLength = size(); val extraEnd = input.filePointer + extraLength; require(extraEnd <= infoEnd)
                    val maskLength = size(); val maskEnd = input.filePointer+maskLength
                    var mt = top; var ml = left; var mw = width; var mh = height; var md = 255; var me = true
                    if(maskLength > 0) {
                        require(maskLength >= 20); mt = input.readInt(); ml = input.readInt(); val mb = input.readInt(); val mr = input.readInt(); mh = mb-mt; mw = mr-ml
                        require(mw in 0..8192 && mh in 0..8192); md = input.readUnsignedByte(); val mf = input.readUnsignedByte()
                        require(mf and 24 == 0) { "PSD mask parameters / real masks are unsupported" }
                        if(mf and 1 != 0) { mt += top; ml += left }; me = mf and 2 == 0
                        require(mf and 4 == 0) { "Inverted PSD masks must be applied before import" }
                    }
                    input.seek(maskEnd); skipSection(); val nameLength = input.readUnsignedByte(); val nameBytes = ByteArray(nameLength).also(input::readFully)
                    var name = nameBytes.toString(Charsets.ISO_8859_1); input.skipBytes((4-(nameLength+1)%4)%4); var section = 0
                    while(input.filePointer+12 <= extraEnd) {
                        require(input.code() == "8BIM"); val key = input.code(); val length = size(); val end = input.filePointer+length
                        require(end <= extraEnd && key in allowed) { "PSD layer feature $key is unsupported; export raster layers without effects" }
                        when(key) {
                            "luni" -> { val units = input.readInt(); require(units in 0..16384 && units*2L <= length-4); name = CharArray(units) { input.readChar() }.concatToString() }
                            "lsct", "lsdk" -> { section = input.readInt(); if(length >= 12) { require(input.code() == "8BIM"); blend = input.code() } }
                        }
                        input.seek(end+length%2)
                    }
                    input.seek(extraEnd)
                    records += Record(Layer(name, top, left, width, height, blend, opacity, flags and 2 == 0, clip != 0,
                        section, maskTop = mt, maskLeft = ml, maskWidth = mw, maskHeight = mh, maskDefault = md, maskEnabled = me), channels)
                }
                records.indices.forEach { index ->
                    val record = records[index]; val layer = record.layer
                    val pixels = IntArray(layer.width*layer.height) { -0x1000000 }; var mask: ByteArray? = null
                    record.channels.forEach { channel ->
                        val end = input.filePointer+channel.length; require(end <= infoEnd)
                        val width = if(channel.id == -2) layer.maskWidth else layer.width
                        val height = if(channel.id == -2) layer.maskHeight else layer.height
                        val compression = input.readUnsignedShort(); require(compression in 0..3) { "Unknown PSD channel compression $compression" }
                        val lengths = if(compression == 1) IntArray(height) { input.readUnsignedShort() } else null
                        // ZIP (2) and ZIP with prediction (3): the whole channel deflated; prediction stores each byte as the change from the one before in its row.
                        val zipped = if(compression >= 2) inflateChannel(ByteArray((end-input.filePointer).toInt()).also(input::readFully), width, height, predicted = compression == 3) else null
                        val bytes = ByteArray(width); if(channel.id == -2) mask = ByteArray(width*height)
                        for(y in 0 until height) {
                            if(zipped != null) zipped.copyInto(bytes, 0, y*width, y*width+width)
                            else if(lengths == null) input.readFully(bytes) else {
                                val compressed = ByteArray(lengths[y]).also(input::readFully); decodePackBits(compressed, bytes)
                            }
                            if(channel.id == -2) bytes.copyInto(requireNotNull(mask), y*width) else {
                                val shift = when(channel.id) { -1 -> 24; 0 -> 16; 1 -> 8; else -> 0 }
                                for(x in 0 until width) pixels[y*width+x] = (pixels[y*width+x] and (255 shl shift).inv()) or (bytes[x].toInt().and(255) shl shift)
                            }
                        }
                        require(input.filePointer == end) { "PSD channel byte count mismatch" }
                    }
                    records[index] = record.copy(layer = layer.copy(pixels = pixels, mask = mask))
                }
            }
        }
        if(records.isEmpty()) {
            input.seek(sectionEnd); val compression = input.readUnsignedShort(); require(compression in 0..1)
            val counts = if(compression == 1) IntArray(h*compositeChannels) { input.readUnsignedShort() } else null
            val pixels = IntArray(w*h) { -0x1000000 }; val row = ByteArray(w)
            repeat(compositeChannels) { c -> repeat(h) { y ->
                if(counts == null) input.readFully(row) else decodePackBits(ByteArray(counts[c*h+y]).also(input::readFully), row)
                val shift = listOf(16,8,0,24)[c]; repeat(w) { x -> pixels[y*w+x] = (pixels[y*w+x] and (255 shl shift).inv()) or (row[x].toInt().and(255) shl shift) }
            } }; return Image(w, h, listOf(Layer("Composite", width=w, height=h, pixels=pixels)))
        }
        Image(w, h, records.map(Record::layer))
    }

    /** A deflated 8-bit channel of [width] × [height]; [predicted] undoes the per-row byte deltas. */
    internal fun inflateChannel(source: ByteArray, width: Int, height: Int, predicted: Boolean): ByteArray {
        val expected = width.toLong() * height
        require(expected <= Int.MAX_VALUE) { "PSD channel too large" }
        val out = ByteArray(expected.toInt())
        val inflater = java.util.zip.Inflater()
        try {
            inflater.setInput(source)
            var n = 0
            while(n < out.size && !inflater.finished()) {
                val got = inflater.inflate(out, n, out.size - n)
                if(got == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                n += got
            }
            require(n == out.size) { "PSD ZIP channel is truncated" }
        } finally { inflater.end() }
        if(predicted) for(y in 0 until height) for(x in 1 until width) {
            val i = y*width+x; out[i] = (out[i] + out[i-1]).toByte()
        }
        return out
    }

    private fun decodePackBits(source: ByteArray, output: ByteArray) {
        var i = 0; var p = 0
        while(i < source.size) { val n = source[i++].toInt(); when {
            n >= 0 -> { val count = n+1; require(i+count <= source.size && p+count <= output.size); source.copyInto(output,p,i,i+count); i+=count; p+=count }
            n >= -127 -> { val count = 1-n; require(i < source.size && p+count <= output.size); output.fill(source[i++],p,p+count); p+=count }
        } }; require(p == output.size) { "Incomplete PSD RLE row" }
    }
}
