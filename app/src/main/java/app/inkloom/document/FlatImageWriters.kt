package app.inkloom.document

import android.graphics.Bitmap
import android.os.Build
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The single-image formats CSP's File > Export (Single Layer) offers beside PNG, JPEG and TIFF.
 * Rows come top to bottom as unpremultiplied ARGB, one [IntArray] of the image width each.
 */
object FlatImageWriters {
    /** WebP: lossless at quality 100 (CSP's "Prioritize quality"), lossy below it ("Prioritize file size"). */
    fun writeWebp(bitmap: Bitmap, quality: Int, output: OutputStream) {
        val lossless = quality >= MAX_QUALITY
        val format = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> if (lossless) Bitmap.CompressFormat.WEBP_LOSSLESS else Bitmap.CompressFormat.WEBP_LOSSY
            else -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        }
        check(bitmap.compress(format, quality.coerceIn(1, MAX_QUALITY), output)) { "Could not encode WebP" }
    }

    /** A 24-bit Windows bitmap, rows stored top down (negative height), with [dpi] as pixels per metre. */
    fun writeBmp(output: OutputStream, width: Int, height: Int, dpi: Float, row: (Int, IntArray) -> Unit) {
        require(width > 0 && height > 0)
        val stride = (width * 3 + 3) / 4 * 4
        val imageBytes = stride.toLong() * height
        require(imageBytes + BMP_HEADER <= Int.MAX_VALUE) { "Image too large for BMP" }
        val perMetre = Math.round((dpi.takeIf { it.isFinite() && it > 0f } ?: 72f) / 0.0254f)
        output.write(le(BMP_HEADER) {
            put('B'.code.toByte()); put('M'.code.toByte()); putInt((BMP_HEADER + imageBytes).toInt()); putInt(0); putInt(BMP_HEADER)
            putInt(40); putInt(width); putInt(-height); putShort(1); putShort(24); putInt(0); putInt(imageBytes.toInt())
            putInt(perMetre); putInt(perMetre); putInt(0); putInt(0)
        })
        val pixels = IntArray(width); val bytes = ByteArray(stride)
        for (y in 0 until height) {
            row(y, pixels)
            for (x in 0 until width) { val p = pixels[x]; bytes[x * 3] = p.toByte(); bytes[x * 3 + 1] = (p ushr 8).toByte(); bytes[x * 3 + 2] = (p ushr 16).toByte() }
            output.write(bytes)
        }
    }

    /** An uncompressed Truevision Targa 2.0: 32-bit with alpha when [alpha], else 24-bit; top-left origin. */
    fun writeTarga(output: OutputStream, width: Int, height: Int, alpha: Boolean, row: (Int, IntArray) -> Unit) {
        require(width in 1..0xFFFF && height in 1..0xFFFF) { "Targa supports up to 65535 px a side" }
        val depth = if (alpha) 4 else 3
        output.write(le(TGA_HEADER) {
            put(0); put(0); put(TGA_TRUE_COLOR); putShort(0); putShort(0); put(0)
            putShort(0); putShort(0); putShort(width.toShort()); putShort(height.toShort())
            put((depth * 8).toByte()); put((TGA_TOP_LEFT or if (alpha) 8 else 0).toByte())
        })
        val pixels = IntArray(width); val bytes = ByteArray(width * depth)
        for (y in 0 until height) {
            row(y, pixels)
            for (x in 0 until width) {
                val p = pixels[x]; val i = x * depth
                bytes[i] = p.toByte(); bytes[i + 1] = (p ushr 8).toByte(); bytes[i + 2] = (p ushr 16).toByte()
                if (alpha) bytes[i + 3] = (p ushr 24).toByte()
            }
            output.write(bytes)
        }
        // Targa 2.0 footer: no extension or developer area.
        output.write(le(26) { putInt(0); putInt(0); put("TRUEVISION-XFILE".toByteArray(Charsets.US_ASCII)); put('.'.code.toByte()); put(0) })
    }

    private fun le(size: Int, block: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(block).array()

    const val MAX_QUALITY = 100
    private const val BMP_HEADER = 54
    private const val TGA_HEADER = 18
    private const val TGA_TRUE_COLOR: Byte = 2
    private const val TGA_TOP_LEFT = 0x20
}
