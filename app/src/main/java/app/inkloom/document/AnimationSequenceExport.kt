package app.inkloom.document

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * CSP's Export animation › Image sequence: one PNG per frame of playback (a cel held for three frames
 * is three files), numbered from 1 and zipped. The play order and tag apply, as in the other exports.
 */
object AnimationSequenceExport {
    private const val PNG_CACHE = 48

    /** The cel shown at each frame of playback, by layer id; cels whose layer is gone are skipped. */
    fun frameCels(page: InkPage, folderId: String): List<String> {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return emptyList()
        val existing = page.layers.mapTo(hashSetOf()) { it.id }
        return folder.played.filter { it.isEmpty || it.layerId in existing }.flatMap { cel -> List(cel.frames) { cel.layerId } }
    }

    /** The file name of frame [index] (from 0) of [count]: frame_0001.png, with more digits past 9999 frames. */
    fun fileName(index: Int, count: Int): String {
        val digits = maxOf(4, count.toString().length)
        return "frame_" + (index + 1).toString().padStart(digits, '0') + ".png"
    }

    /**
     * Writes the zip of numbered PNGs at [width] (pixel art at whole multiples, as [AnimationExport.render]).
     * Each drawing is rendered and encoded once, however many frames show it.
     */
    fun write(assets: DocumentAssetService, page: InkPage, clip: String, width: Int, out: OutputStream, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val states = AnimationClock.states(page, clip)
        require(states.isNotEmpty()) { "The animation has no cels" }
        val encoded = HashMap<FrameState, ByteArray>()
        ZipOutputStream(out).use { zip ->
            states.forEachIndexed { index, state ->
                // Moving keyframes make every frame new, so only a few encoded frames are kept.
                if (state !in encoded && encoded.size >= PNG_CACHE) encoded.clear()
                val png = encoded.getOrPut(state) { encode(AnimationExport.render(assets, page, width, state)) }
                zip.putNextEntry(ZipEntry(fileName(index, states.size)))
                zip.write(png)
                zip.closeEntry()
                onProgress(index + 1, states.size)
            }
        }
    }

    private fun encode(frame: AnimationExport.Rendered): ByteArray {
        val bitmap = android.graphics.Bitmap.createBitmap(frame.pixels, frame.width, frame.height, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            return java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        } finally { bitmap.recycle() }
    }
}
