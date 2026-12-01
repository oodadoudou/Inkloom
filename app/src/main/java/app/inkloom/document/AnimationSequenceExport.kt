package app.inkloom.document

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * CSP's Export animation › Image sequence: one image per frame of the range at the chosen frame rate
 * (a cel held for three frames is three files), named by CSP's prefix, separator, start number and
 * suffix, as BMP, JPEG, PNG or WebP, zipped. The play order and tag apply, as in the other exports.
 */
object AnimationSequenceExport {
    private const val PNG_CACHE = 48

    /** The cel shown at each frame of playback, by layer id; cels whose layer is gone are skipped. */
    fun frameCels(page: InkPage, folderId: String): List<String> {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return emptyList()
        val existing = page.layers.mapTo(hashSetOf()) { it.id }
        return folder.played.filter { it.isEmpty || it.layerId in existing }.flatMap { cel -> List(cel.frames) { cel.layerId } }
    }

    /**
     * Writes the zip of numbered PNGs at [width] (pixel art at whole multiples, as [AnimationExport.render]).
     * Each drawing is rendered and encoded once, however many frames show it.
     */
    fun write(assets: DocumentAssetService, page: InkPage, clip: String, options: AnimationExportOptions, out: OutputStream, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val states = AnimationExportFrames.states(page, clip, options).first
        require(states.isNotEmpty()) { "The animation has no cels" }
        val encoded = HashMap<FrameState, ByteArray>()
        // JPEG and BMP have no transparency; the paper shows.
        val transparent = options.transparency && options.imageFormat in setOf(SequenceImageFormat.PNG, SequenceImageFormat.WEBP)
        ZipOutputStream(out).use { zip ->
            states.forEachIndexed { index, state ->
                // Moving keyframes make every frame new, so only a few encoded frames are kept.
                if (state !in encoded && encoded.size >= PNG_CACHE) encoded.clear()
                val image = encoded.getOrPut(state) { encode(AnimationExport.render(assets, page, options.width, state, transparent), options) }
                zip.putNextEntry(ZipEntry(AnimationExportFrames.fileName(options, index, states.size)))
                zip.write(image)
                zip.closeEntry()
                onProgress(index + 1, states.size)
            }
        }
    }

    private fun encode(frame: AnimationExport.Rendered, options: AnimationExportOptions): ByteArray {
        if (options.imageFormat == SequenceImageFormat.BMP) return bmp(frame.pixels, frame.width, frame.height)
        val bitmap = android.graphics.Bitmap.createBitmap(frame.pixels, frame.width, frame.height, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            return java.io.ByteArrayOutputStream().also { out ->
                when (options.imageFormat) {
                    SequenceImageFormat.JPEG -> bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, options.jpegQuality.coerceIn(1, 100), out)
                    SequenceImageFormat.WEBP -> AnimatedWebpEncoder.compressWebp(bitmap, lossless = true, quality = 100, out = out)
                    else -> bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
                }
            }.toByteArray()
        } finally { bitmap.recycle() }
    }

    /** A 24-bit BMP of opaque [argb] pixels (bottom-up rows padded to four bytes). */
    fun bmp(argb: IntArray, width: Int, height: Int): ByteArray {
        val row = (width * 3 + 3) / 4 * 4
        val size = 54 + row * height
        val out = java.nio.ByteBuffer.allocate(size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.put('B'.code.toByte()).put('M'.code.toByte()).putInt(size).putInt(0).putInt(54)
        out.putInt(40).putInt(width).putInt(height).putShort(1).putShort(24).putInt(0).putInt(row * height).putInt(2835).putInt(2835).putInt(0).putInt(0)
        for (y in height - 1 downTo 0) {
            for (x in 0 until width) {
                val p = argb[y * width + x]
                val a = p ushr 24 and 255
                // Transparency shows white, as on paper.
                fun c(shift: Int) = (((p ushr shift and 255) * a + 255 * (255 - a)) / 255).toByte()
                out.put(c(0)).put(c(8)).put(c(16))
            }
            repeat(row - width * 3) { out.put(0) }
        }
        return out.array()
    }
}
