package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.OutputStream

/**
 * CSP's Animated WebP: each frame compressed by Android's WebP encoder (lossless for Prioritize
 * quality, lossy at a quality for Prioritize file size), its image chunks wrapped as an animation
 * frame in one extended WebP file (VP8X, ANIM, ANMF), every frame the full canvas and not blended.
 */
object AnimatedWebpEncoder {
    /** [frames] of [width] × [height] ARGB pixels, each shown [delaysMs]; [loops] 0 repeats for ever. */
    fun write(out: OutputStream, frames: List<IntArray>, width: Int, height: Int, delaysMs: List<Int>, loops: Int,
              lossless: Boolean, quality: Int, transparency: Boolean) {
        require(frames.isNotEmpty() && frames.size == delaysMs.size) { "An animation needs frames and their times" }
        val body = ByteArrayOutputStream()
        // VP8X: animation, and alpha when kept.
        body.chunk("VP8X", ByteArray(10).also { b ->
            b[0] = ((if (transparency) 0x10 else 0) or 0x02).toByte()
            put24(b, 4, width - 1); put24(b, 7, height - 1)
        })
        // ANIM: background (transparent white) and the loop count.
        body.chunk("ANIM", byteArrayOf(-1, -1, -1, 0, (loops and 255).toByte(), (loops ushr 8 and 255).toByte()))
        frames.forEachIndexed { index, pixels ->
            val image = imageChunks(pixels, width, height, lossless, quality, transparency)
            val header = ByteArray(16)
            put24(header, 6, width - 1); put24(header, 9, height - 1); put24(header, 12, delaysMs[index].coerceIn(1, 0xFFFFFF))
            // Do not blend with the previous frame; keep it (each frame covers the canvas).
            header[15] = 0x02
            body.chunk("ANMF", header + image)
        }
        val payload = body.toByteArray()
        out.write("RIFF".toByteArray(Charsets.US_ASCII)); out.write(le32(payload.size + 4))
        out.write("WEBP".toByteArray(Charsets.US_ASCII)); out.write(payload); out.flush()
    }

    /** The frame's image chunks (ALPH and VP8, or VP8L) from Android's still WebP, without its RIFF header or VP8X. */
    private fun imageChunks(pixels: IntArray, width: Int, height: Int, lossless: Boolean, quality: Int, transparency: Boolean): ByteArray {
        val argb = if (transparency) pixels else IntArray(pixels.size) { i -> overWhite(pixels[i]) }
        val bitmap = android.graphics.Bitmap.createBitmap(argb, width, height, android.graphics.Bitmap.Config.ARGB_8888)
        val webp = try {
            ByteArrayOutputStream().also { compressWebp(bitmap, lossless, quality, it) }.toByteArray()
        } finally { bitmap.recycle() }
        return stillImageChunks(webp)
    }

    /**
     * A still WebP of [bitmap]: lossless, or lossy at [quality]. Before Android 11 there is one WebP format,
     * which is lossless at quality 100.
     */
    @Suppress("DEPRECATION")
    fun compressWebp(bitmap: android.graphics.Bitmap, lossless: Boolean, quality: Int, out: OutputStream) {
        val format = when {
            android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R -> android.graphics.Bitmap.CompressFormat.WEBP
            lossless -> android.graphics.Bitmap.CompressFormat.WEBP_LOSSLESS
            else -> android.graphics.Bitmap.CompressFormat.WEBP_LOSSY
        }
        bitmap.compress(format, if (lossless) 100 else quality.coerceIn(0, 99), out)
    }

    /** The image chunks of a still WebP file: everything after "RIFF size WEBP" except VP8X, ICCP and EXIF/XMP. */
    fun stillImageChunks(webp: ByteArray): ByteArray {
        require(webp.size >= 12 && String(webp, 0, 4, Charsets.US_ASCII) == "RIFF" && String(webp, 8, 4, Charsets.US_ASCII) == "WEBP") { "Not a WebP file" }
        val out = ByteArrayOutputStream()
        var offset = 12
        while (offset + 8 <= webp.size) {
            val id = String(webp, offset, 4, Charsets.US_ASCII)
            val size = (webp[offset + 4].toInt() and 255) or ((webp[offset + 5].toInt() and 255) shl 8) or
                ((webp[offset + 6].toInt() and 255) shl 16) or ((webp[offset + 7].toInt() and 255) shl 24)
            val padded = size + (size and 1)
            if (id == "ALPH" || id == "VP8 " || id == "VP8L") out.write(webp, offset, minOf(8 + padded, webp.size - offset))
            offset += 8 + padded
        }
        return out.toByteArray()
    }

    private fun overWhite(p: Int): Int {
        val a = p ushr 24 and 255
        if (a == 255) return p
        fun c(shift: Int) = ((p ushr shift and 255) * a + 255 * (255 - a)) / 255
        return (0xFF shl 24) or (c(16) shl 16) or (c(8) shl 8) or c(0)
    }

    private fun ByteArrayOutputStream.chunk(id: String, data: ByteArray) {
        write(id.toByteArray(Charsets.US_ASCII)); write(le32(data.size)); write(data)
        if (data.size % 2 == 1) write(0)
    }

    private fun put24(b: ByteArray, at: Int, v: Int) { b[at] = (v and 255).toByte(); b[at + 1] = (v ushr 8 and 255).toByte(); b[at + 2] = (v ushr 16 and 255).toByte() }

    private fun le32(v: Int) = byteArrayOf((v and 255).toByte(), (v ushr 8 and 255).toByte(), (v ushr 16 and 255).toByte(), (v ushr 24 and 255).toByte())
}
