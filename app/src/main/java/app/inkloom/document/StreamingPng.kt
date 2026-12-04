package app.inkloom.document

import java.io.DataOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * Scanlines encoded incrementally: RGBA, or grey, grey with alpha or 1 bit as [channels] asks.
 * Memory is independent of the full image height.
 */
object StreamingPng {
    /** Preferences > File > PNG compression, as a zlib level 0..9. */
    @Volatile var compressionLevel: Int = 6

    fun write(output: OutputStream, width: Int, height: Int, dpi: Float = 300f, iccProfile: ByteArray? = null,
              channels: ExportChannels = ExportChannels.RGBA, row: (Int, IntArray) -> Unit) {
        require(width in 1..8192 && height in 1..8192)
        // An RGB profile cannot describe grey samples; those stay sRGB.
        val profileBytes = iccProfile.takeIf { channels == ExportChannels.RGBA }
        val stream = DataOutputStream(output)
        stream.write(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10))
        fun chunk(type: String, bytes: ByteArray, length: Int = bytes.size) {
            val name = type.toByteArray(Charsets.US_ASCII)
            stream.writeInt(length); stream.write(name); stream.write(bytes, 0, length)
            val crc = CRC32().also { it.update(name); it.update(bytes, 0, length) }
            stream.writeInt(crc.value.toInt())
        }
        val header = java.io.ByteArrayOutputStream().also { DataOutputStream(it).use { data ->
            data.writeInt(width); data.writeInt(height); data.write(byteArrayOf(bitDepth(channels), colorType(channels), 0, 0, 0))
        } }.toByteArray()
        chunk("IHDR", header)
        if(profileBytes==null) chunk("sRGB", byteArrayOf(0)) else {
            require(profileBytes.size in 128..16*1024*1024)
            val profile=java.io.ByteArrayOutputStream()
            profile.write("Inkloom ICC".toByteArray(Charsets.US_ASCII));profile.write(0);profile.write(0)
            java.util.zip.DeflaterOutputStream(profile).use { it.write(profileBytes) }
            chunk("iCCP",profile.toByteArray())
        }
        val density = (dpi * 1000 / 25.4f).toInt().coerceAtLeast(1)
        val physical = java.io.ByteArrayOutputStream().also { DataOutputStream(it).use { data ->
            data.writeInt(density); data.writeInt(density); data.writeByte(1)
        } }.toByteArray()
        chunk("pHYs", physical)
        val deflater = Deflater(compressionLevel.coerceIn(0, 9))
        val pixels = IntArray(width); val scanline = ByteArray(1 + rowBytes(channels, width)); val compressed = ByteArray(64 * 1024)
        try {
            for (y in 0 until height) {
                row(y, pixels); scanline[0] = 0
                encodeRow(pixels, scanline, channels)
                deflater.setInput(scanline)
                while (!deflater.needsInput()) { val count = deflater.deflate(compressed); if (count > 0) chunk("IDAT", compressed, count) }
            }
            deflater.finish()
            while (!deflater.finished()) { val count = deflater.deflate(compressed); if (count > 0) chunk("IDAT", compressed, count) }
            chunk("IEND", byteArrayOf()); stream.flush()
        } finally { deflater.end() }
    }

    private fun bitDepth(channels: ExportChannels): Byte = if (channels == ExportChannels.BILEVEL) 1 else 8
    private fun colorType(channels: ExportChannels): Byte = when (channels) {
        ExportChannels.RGBA -> 6; ExportChannels.GRAY, ExportChannels.BILEVEL -> 0; ExportChannels.GRAY_ALPHA -> 4
    }
    private fun rowBytes(channels: ExportChannels, width: Int): Int = when (channels) {
        ExportChannels.RGBA -> width * 4; ExportChannels.GRAY -> width; ExportChannels.GRAY_ALPHA -> width * 2; ExportChannels.BILEVEL -> (width + 7) / 8
    }

    /** One straight ARGB row as PNG samples after the filter byte. Grey without alpha is flattened over white. */
    internal fun encodeRow(pixels: IntArray, scanline: ByteArray, channels: ExportChannels) {
        when (channels) {
            ExportChannels.RGBA -> for (x in pixels.indices) {
                val pixel = pixels[x]; val i = 1 + x * 4
                scanline[i] = (pixel ushr 16).toByte(); scanline[i+1] = (pixel ushr 8).toByte()
                scanline[i+2] = pixel.toByte(); scanline[i+3] = (pixel ushr 24).toByte()
            }
            ExportChannels.GRAY -> for (x in pixels.indices) scanline[1 + x] = ExportColorConversion.luma(ExportColorConversion.overWhite(pixels[x])).toByte()
            ExportChannels.GRAY_ALPHA -> for (x in pixels.indices) {
                scanline[1 + x * 2] = ExportColorConversion.luma(pixels[x]).toByte(); scanline[2 + x * 2] = (pixels[x] ushr 24).toByte()
            }
            ExportChannels.BILEVEL -> {
                // PNG grey: 1 is white.
                scanline.fill(0, 1)
                for (x in pixels.indices) if (!ExportColorConversion.isDark(pixels[x])) scanline[1 + x / 8] = (scanline[1 + x / 8].toInt() or (0x80 ushr (x % 8))).toByte()
            }
        }
    }
}
