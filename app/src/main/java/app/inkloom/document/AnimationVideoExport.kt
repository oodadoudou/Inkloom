package app.inkloom.document

import androidx.core.graphics.scale
import java.io.FileDescriptor
import kotlin.math.roundToInt

/**
 * MP4 (H.264) export of an animation folder, as CSP's File > Export animation > Movie: every
 * animation frame at the folder's frame rate, each cel repeated for its duration. Frames are
 * rendered like the animated GIF (paper and the other layers, never onion skin) and given to the
 * encoder as YUV with explicit timestamps, so timing is exact whatever the device's encoder.
 */
object AnimationVideoExport {
    private const val YUV_CACHE = 24

    private fun frameYuv(assets: DocumentAssetService, page: InkPage, state: FrameState, w: Int, h: Int): ByteArray {
        val pagePixels = AnimationFrameRenderer.bitmap(assets, page, state, w)
        val scaled = pagePixels.scale(w, h)
        try {
            val argb = IntArray(w * h).also { scaled.getPixels(it, 0, w, 0, 0, w, h) }
            return VideoFrames.i420(argb, w, h)
        } finally { if (scaled !== pagePixels) scaled.recycle(); pagePixels.recycle() }
    }

    /** H.264 encoders want even sizes, many a multiple of 16. */
    fun videoSize(width: Int, pageWidth: Float, pageHeight: Float): Pair<Int, Int> {
        val w = ((width.coerceIn(160, 1920) + 8) / 16) * 16
        val h = (((w * pageHeight / pageWidth.coerceAtLeast(1f)).roundToInt() + 8) / 16 * 16).coerceIn(16, 2160)
        return w to h
    }

    /** The cel shown at each animation frame, in order. */
    fun frameCels(page: InkPage, folderId: String): List<String> {
        val folder = page.layers.firstOrNull { it.id == folderId }?.animation ?: return emptyList()
        return folder.played.filter { cel -> cel.isEmpty || page.layers.any { it.id == cel.layerId } }.flatMap { cel -> List(cel.frames) { cel.layerId } }
    }

    /** Writes [clip] (an animation folder, or [AnimationClock.WHOLE_PAGE]) as an MP4, at CSP's Movie size, range and frame rate. */
    fun write(assets: DocumentAssetService, page: InkPage, clip: String, options: AnimationExportOptions, output: FileDescriptor, onProgress: (Int, Int) -> Unit = { _, _ -> }) {
        val (states, rate) = AnimationExportFrames.states(page, clip, options)
        require(states.isNotEmpty()) { "The animation has no cels" }
        val (w, h) = videoSize(options.width, PageCropTransform.visibleWidth(page), PageCropTransform.visibleHeight(page))
        // Each look is rendered once; repeated frames reuse its YUV planes. Moving keyframes make every
        // frame new, so the cache stays small.
        val rendered = HashMap<FrameState, ByteArray>()
        fun yuv(state: FrameState): ByteArray = rendered[state] ?: run {
            if (rendered.size >= YUV_CACHE) rendered.clear()
            rendered.getOrPut(state) { frameYuv(assets, page, state, w, h) }
        }
        H264VideoWriter.write(w, h, rate, states.size, output, { yuv(states[it]) }, onProgress, audio = MediaExport.movieSound(page, clip, options))
    }
}

/** RGB to YUV 4:2:0 (BT.601, limited range) and copying it into an encoder's input image whatever its plane layout. */
object VideoFrames {
    fun i420(argb: IntArray, w: Int, h: Int): ByteArray {
        val out = ByteArray(w * h * 3 / 2)
        val uOffset = w * h; val vOffset = uOffset + w * h / 4
        for (y in 0 until h) for (x in 0 until w) {
            val p = argb[y * w + x]
            // Transparency shows white, as on paper.
            val a = (p ushr 24 and 255) / 255f
            val r = ((p ushr 16 and 255) * a + 255 * (1 - a)); val g = ((p ushr 8 and 255) * a + 255 * (1 - a)); val b = ((p and 255) * a + 255 * (1 - a))
            out[y * w + x] = (16 + .257f * r + .504f * g + .098f * b).roundToInt().coerceIn(0, 255).toByte()
            if (y % 2 == 0 && x % 2 == 0) {
                val i = (y / 2) * (w / 2) + x / 2
                out[uOffset + i] = (128 - .148f * r - .291f * g + .439f * b).roundToInt().coerceIn(0, 255).toByte()
                out[vOffset + i] = (128 + .439f * r - .368f * g - .071f * b).roundToInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    /** I420 to NV12: the same luma, then interleaved U and V. */
    fun nv12(i420: ByteArray, w: Int, h: Int): ByteArray {
        val out = i420.copyOf(); val luma = w * h; val quarter = luma / 4
        for (i in 0 until quarter) { out[luma + 2 * i] = i420[luma + i]; out[luma + 2 * i + 1] = i420[luma + quarter + i] }
        return out
    }

    fun fill(image: android.media.Image, i420: ByteArray, w: Int, h: Int) {
        val planes = image.planes
        val offsets = intArrayOf(0, w * h, w * h + w * h / 4)
        for (plane in 0 until 3) {
            val pw = if (plane == 0) w else w / 2; val ph = if (plane == 0) h else h / 2
            val buffer = planes[plane].buffer; val row = planes[plane].rowStride; val pixel = planes[plane].pixelStride
            for (y in 0 until ph) for (x in 0 until pw) buffer.put(y * row + x * pixel, i420[offsets[plane] + y * pw + x])
        }
    }
}
