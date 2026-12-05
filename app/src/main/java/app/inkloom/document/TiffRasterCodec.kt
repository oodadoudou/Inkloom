package app.inkloom.document

import java.io.*
import java.util.zip.InflaterInputStream

/** TIFF 6.0 chunky 8-bit RGB/RGBA, 8-bit grey (with alpha) and 1-bit bilevel: raw, PackBits and Deflate, multiple IFDs on read. */
object TiffRasterCodec {
    /**
     * A decoded image. [profile] is its embedded ICC profile; a CMYK image also has its inks in
     * [cmyk] (C, M, Y, K a pixel, 0 none to 255 full), and [pixels] is then a plain conversion
     * until it is converted through its profile.
     */
    data class Image(val width: Int, val height: Int, val dpi: Float, val pixels: IntArray,
        val profile: ByteArray? = null, val cmyk: ByteArray? = null)

    /**
     * One uncompressed strip, big endian, in [channels]: RGBA or grey with straight alpha
     * (ExtraSamples 2), grey flattened over white (BlackIsZero), or 1 bit (WhiteIsZero, 1 is ink).
     */
    fun write(output: OutputStream, width: Int, height: Int, dpi: Float, channels: ExportChannels = ExportChannels.RGBA,
        /** An ICC profile to embed (tag 34675), the profile the RGB pixels are in. */
        profile: ByteArray? = null, row: (Int, IntArray) -> Unit) {
        require(width in 1..8192 && height in 1..8192 && dpi.isFinite() && dpi > 0)
        require(profile == null || profile.size in 128..16 * 1024 * 1024)
        val layout = Layout.of(channels, width)
        val out = DataOutputStream(output)
        val count = (if (layout.alpha) 13 else 12) + if (profile != null) 1 else 0
        val ifdEnd = 8 + 2 + count * 12 + 4
        val bitsOffset = ifdEnd; val bitsBytes = if (layout.samples > 2) layout.samples * 2 else 0
        val resolution = bitsOffset + bitsBytes
        val profileOffset = resolution + 16
        val profileBytes = profile?.let { it.size + it.size % 2 } ?: 0
        val pixelsOffset = profileOffset + profileBytes
        out.writeBytes("MM"); out.writeShort(42); out.writeInt(8); out.writeShort(count)
        fun tag(id: Int, type: Int, n: Int, value: Int) { out.writeShort(id); out.writeShort(type); out.writeInt(n); out.writeInt(value) }
        val bits = when (layout.samples) { 1 -> layout.bits shl 16; 2 -> (8 shl 16) or 8; else -> bitsOffset }
        tag(256, 4, 1, width); tag(257, 4, 1, height); tag(258, 3, layout.samples, bits)
        tag(259, 3, 1, 1 shl 16); tag(262, 3, 1, layout.photometric shl 16); tag(273, 4, 1, pixelsOffset)
        tag(277, 3, 1, layout.samples shl 16); tag(278, 4, 1, height); tag(279, 4, 1, layout.rowBytes * height)
        tag(282, 5, 1, resolution); tag(283, 5, 1, resolution + 8); tag(296, 3, 1, 2 shl 16)
        if (layout.alpha) tag(338, 3, 1, 2 shl 16)
        if (profile != null) tag(34675, 7, profile.size, profileOffset)
        out.writeInt(0)
        repeat(bitsBytes / 2) { out.writeShort(8) }; repeat(2) { out.writeInt((dpi * 1000).toInt()); out.writeInt(1000) }
        if (profile != null) { out.write(profile); if (profile.size % 2 == 1) out.write(0) }
        val line = IntArray(width); val bytes = ByteArray(layout.rowBytes)
        for (y in 0 until height) { row(y, line); encodeRow(line, bytes, channels); out.write(bytes) }
        out.flush()
    }

    private data class Layout(val samples: Int, val bits: Int, val photometric: Int, val alpha: Boolean, val rowBytes: Int) {
        companion object {
            fun of(channels: ExportChannels, width: Int) = when (channels) {
                ExportChannels.RGBA -> Layout(4, 8, 2, true, width * 4)
                ExportChannels.GRAY -> Layout(1, 8, 1, false, width)
                ExportChannels.GRAY_ALPHA -> Layout(2, 8, 1, true, width * 2)
                ExportChannels.BILEVEL -> Layout(1, 1, 0, false, (width + 7) / 8)
            }
        }
    }

    private fun encodeRow(line: IntArray, bytes: ByteArray, channels: ExportChannels) {
        when (channels) {
            ExportChannels.RGBA -> line.forEachIndexed { x, p ->
                bytes[x*4] = (p ushr 16).toByte(); bytes[x*4+1] = (p ushr 8).toByte(); bytes[x*4+2] = p.toByte(); bytes[x*4+3] = (p ushr 24).toByte()
            }
            ExportChannels.GRAY -> line.forEachIndexed { x, p -> bytes[x] = ExportColorConversion.luma(ExportColorConversion.overWhite(p)).toByte() }
            ExportChannels.GRAY_ALPHA -> line.forEachIndexed { x, p -> bytes[x*2] = ExportColorConversion.luma(p).toByte(); bytes[x*2+1] = (p ushr 24).toByte() }
            ExportChannels.BILEVEL -> PsdBitmapWriter.packBits(line, bytes)
        }
    }

    /** TIFF separated CMYK, no alpha, with the actual printer ICC profile embedded. */
    /** [profile] is embedded (tag 34675) when given; without it the file is plain CMYK, as with "Embed ICC profile" off. */
    fun writeCmyk(output:OutputStream,width:Int,height:Int,dpi:Float,profile:ByteArray?,row:(Int,ByteArray)->Unit) {
        require(width in 1..8192 && height in 1..8192 && dpi.isFinite() && dpi>0 && (profile==null || profile.size in 128..16*1024*1024))
        val out=DataOutputStream(output);val count=if(profile!=null) 14 else 13;val extras=8+2+count*12+4;val profileOffset=extras+24
        val pixelsOffset=profileOffset+(profile?.size ?: 0)
        out.writeBytes("MM");out.writeShort(42);out.writeInt(8);out.writeShort(count)
        fun tag(id:Int,type:Int,n:Int,value:Int) { out.writeShort(id);out.writeShort(type);out.writeInt(n);out.writeInt(value) }
        tag(256,4,1,width);tag(257,4,1,height);tag(258,3,4,extras);tag(259,3,1,1 shl 16);tag(262,3,1,5 shl 16)
        tag(273,4,1,pixelsOffset);tag(277,3,1,4 shl 16);tag(278,4,1,height);tag(279,4,1,width*height*4)
        tag(282,5,1,extras+8);tag(283,5,1,extras+16);tag(296,3,1,2 shl 16);tag(332,3,1,1 shl 16)
        if(profile!=null) tag(34675,7,profile.size,profileOffset)
        out.writeInt(0)
        repeat(4){out.writeShort(8)};repeat(2){out.writeInt((dpi*1000).toInt());out.writeInt(1000)};if(profile!=null) out.write(profile)
        val bytes=ByteArray(width*4);for(y in 0 until height){row(y,bytes);out.write(bytes)};out.flush()
    }

    fun read(file: File): List<Image> = readingFile("TIFF") { readTiff(file) }

    private fun readTiff(file: File): List<Image> = RandomAccessFile(file, "r").use { input ->
        val signature = input.readUnsignedShort(); require(signature == 0x4949 || signature == 0x4d4d) { "Invalid TIFF byte order" }
        val little = signature == 0x4949
        fun short(): Int = input.readUnsignedShort().let { if (little) java.lang.Short.reverseBytes(it.toShort()).toInt().and(65535) else it }
        fun long(): Long = input.readInt().let { if (little) Integer.reverseBytes(it) else it }.toLong().and(0xffffffffL)
        require(short() == 42) { "BigTIFF is not supported" }
        var ifd = long(); val seen = hashSetOf<Long>(); val result = mutableListOf<Image>()
        while (ifd != 0L) {
            require(result.size < 512 && seen.add(ifd) && ifd in 8 until input.length()) { "Invalid TIFF directory" }
            input.seek(ifd); val entries = short(); require(entries <= 4096)
            val tags = mutableMapOf<Int, LongArray>()
            var profile: ByteArray? = null
            repeat(entries) {
                val id = short(); val type = short(); val count = long(); val valuePos = input.filePointer; val offset = long(); val next = input.filePointer
                // The embedded ICC profile (InterColorProfile), kept with the image.
                if (id == 34675 && type == 7 && count in 128L..16L * 1024 * 1024 && offset + count <= input.length()) {
                    input.seek(offset); profile = ByteArray(count.toInt()).also(input::readFully); input.seek(next); return@repeat
                }
                require(count <= 1_048_576)
                if (type in listOf(1, 3, 4, 5)) {
                    val size = when(type) { 1 -> 1; 3 -> 2; 4 -> 4; else -> 8 }
                    input.seek(if (count * size <= 4) valuePos else offset)
                    tags[id] = LongArray(count.toInt() * if (type == 5) 2 else 1) { when(type) { 1 -> input.readUnsignedByte().toLong(); 3 -> short().toLong(); else -> long() } }
                }
                input.seek(next)
            }
            ifd = long()
            fun first(id: Int, default: Int = 0) = tags[id]?.firstOrNull()?.toInt() ?: default
            val w = first(256); val h = first(257); val channels = first(277, 3); val photometric = first(262, 2)
            require(w in 1..8192 && h in 1..8192 && w.toLong()*h <= 67_108_864L)
            val bits = tags[258]?.firstOrNull()?.toInt() ?: 1
            val rgb = photometric == 2 && channels in 3..4 && tags[258]?.all { it == 8L } == true
            val grey = photometric in 0..1 && ((channels in 1..2 && tags[258]?.all { it == 8L } == true) || (channels == 1 && bits == 1))
            // Separated (CMYK) with 8-bit inks, as CSP and Photoshop write it; an extra channel is alpha.
            val separated = photometric == 5 && channels in 4..5 && tags[258]?.all { it == 8L } == true && first(332, 1) == 1
            require((rgb || grey || separated) && first(284, 1) == 1 && first(274, 1) == 1 && first(317, 1) == 1) {
                "TIFF requires chunky 8-bit RGB/RGBA, CMYK or grey, or 1-bit bilevel, top-left orientation and no predictor" }
            val compression = first(259, 1); require(compression in listOf(1, 8, 32946, 32773)) { "TIFF compression $compression is unsupported (raw, Deflate or PackBits required)" }
            val offsets = requireNotNull(tags[273]) { "Tiled TIFF is unsupported" }; val counts = requireNotNull(tags[279]); require(offsets.size == counts.size)
            val rows = first(278, h).coerceAtMost(h); require(rows > 0)
            val bilevel = bits == 1
            val rowBytes = if (bilevel) (w + 7) / 8 else w * channels
            val premultiplied = first(338, 2) == 1
            val pixels = IntArray(w*h); var y = 0
            val inks = if (separated) ByteArray(w * h * 4) else null
            offsets.forEachIndexed { index, position ->
                val stripRows = minOf(rows, h-y); val expected = stripRows*rowBytes
                require(expected >= 0 && counts[index] in 0..(expected.toLong()*2+65536))
                input.seek(position); val bytes = ByteArray(counts[index].toInt()); input.readFully(bytes)
                val data = when(compression) {
                    1 -> bytes
                    8, 32946 -> InflaterInputStream(ByteArrayInputStream(bytes)).use { stream -> readBounded(stream, expected) }
                    else -> unpackBits(bytes, expected)
                }
                require(data.size >= expected) { "Incomplete TIFF strip" }
                for (r in 0 until stripRows) for (x in 0 until w) {
                    pixels[(y+r)*w+x] = when {
                        bilevel -> if ((data[r*rowBytes + x/8].toInt() and (0x80 ushr (x % 8)) != 0) == (photometric == 0)) 0xff000000.toInt() else -1
                        grey -> pixel(data, r*rowBytes + x*channels, channels, photometric == 0, premultiplied)
                        separated -> {
                            val i = r*rowBytes + x*channels
                            System.arraycopy(data, i, requireNotNull(inks), ((y+r)*w+x)*4, 4)
                            val a = if (channels == 5) data[i+4].toInt() and 255 else 255
                            (a shl 24) or (CmykInks.plainRgb(data, i) and 0xFFFFFF)
                        }
                        else -> pixel(data, r*rowBytes + x*channels, channels, premultiplied)
                    }
                }
                y += stripRows
            }
            require(y == h)
            val density = tags[282]?.let { if(it.size >= 2 && it[1] != 0L) it[0].toFloat()/it[1] else 72f } ?: 72f
            result += Image(w, h, density * if(first(296, 2) == 3) 2.54f else 1f, pixels, profile, inks)
        }
        require(result.isNotEmpty()) { "TIFF has no image directories" }; result
    }
    private fun pixel(data: ByteArray, i: Int, channels: Int, premultiplied: Boolean): Int {
        var r = data[i].toInt().and(255); var g = data[i+1].toInt().and(255); var b = data[i+2].toInt().and(255)
        val a = if (channels == 4) data[i+3].toInt().and(255) else 255
        if (channels == 4 && premultiplied && a > 0) { r = (r*255/a).coerceAtMost(255); g = (g*255/a).coerceAtMost(255); b = (b*255/a).coerceAtMost(255) }
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
    private fun pixel(data: ByteArray, i: Int, channels: Int, whiteIsZero: Boolean, premultiplied: Boolean): Int {
        var v = data[i].toInt().and(255).let { if (whiteIsZero) 255 - it else it }
        val a = if (channels == 2) data[i+1].toInt().and(255) else 255
        if (channels == 2 && premultiplied && a > 0) v = (v*255/a).coerceAtMost(255)
        return (a shl 24) or (v shl 16) or (v shl 8) or v
    }
    private fun readBounded(input: InputStream, size: Int): ByteArray {
        val result = ByteArray(size); DataInputStream(input).readFully(result); require(input.read() == -1) { "TIFF strip exceeds declared dimensions" }; return result
    }
    private fun unpackBits(input: ByteArray, size: Int): ByteArray {
        val out = ByteArray(size); var i = 0; var p = 0
        while(i < input.size) { val n = input[i++].toInt(); when {
            n >= 0 -> { val count = n+1; require(i+count <= input.size && p+count <= size); input.copyInto(out, p, i, i+count); p+=count; i+=count }
            n >= -127 -> { val count = 1-n; require(i < input.size && p+count <= size); out.fill(input[i++], p, p+count); p+=count }
        } }; require(p == size); return out
    }
}

/** CMYK inks as RGB without a profile, and through one, for opening CMYK files. */
object CmykInks {
    /** Opaque RGB from C, M, Y, K at [i] (0 none, 255 full): each ink and black darken the paper. */
    fun plainRgb(inks: ByteArray, i: Int): Int {
        val k = 255 - (inks[i + 3].toInt() and 255)
        fun channel(ink: Int) = (255 - (inks[i + ink].toInt() and 255)) * k / 255
        return (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
    }

    /** [pixels] with their colour from [inks] through [convert] (CMYK bytes to RGB bytes), keeping each alpha. */
    fun converted(pixels: IntArray, inks: ByteArray, convert: (ByteArray) -> ByteArray): IntArray {
        val rgb = convert(inks)
        require(rgb.size == pixels.size * 3)
        return IntArray(pixels.size) { p ->
            (pixels[p] and -0x1000000) or ((rgb[p * 3].toInt() and 255) shl 16) or ((rgb[p * 3 + 1].toInt() and 255) shl 8) or (rgb[p * 3 + 2].toInt() and 255)
        }
    }
}
