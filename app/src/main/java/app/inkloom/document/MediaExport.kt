package app.inkloom.document

import java.io.OutputStream
import java.util.UUID

/** Export animation > Audio, the movie export's sound, and File > New from video. */
object MediaExport {
    private const val MAX_CEL_FRAMES = 240

    /** The frames [clip]'s export covers with [options] (from 0) and its frame rate. */
    fun range(page: InkPage, clip: String, options: AnimationExportOptions): Triple<Int, Int, Int> {
        val total = AnimationClock.length(page, clip).coerceAtLeast(1)
        val first = options.start.coerceIn(0, total - 1)
        val last = (options.end ?: (total - 1)).coerceIn(first, total - 1)
        return Triple(first, last - first + 1, AnimationClock.frameRate(page, clip))
    }

    /** The movie export's sound: the audio tracks over the exported frames, encoded as the muxer asks; null when nothing is heard. */
    fun movieSound(page: InkPage, clip: String, options: AnimationExportOptions): AudioMix.AacStream? {
        if (!AudioMix.audible(page)) return null
        val (first, frames, rate) = range(page, clip, options)
        return AudioMix.streamAac(page, rate, first, frames)
    }

    /** CSP's Export animation > Audio: every audio track mixed over the whole timeline, as a WAV file. */
    fun writeAudio(page: InkPage, output: OutputStream) {
        require(page.audioTracks.isNotEmpty()) { "There is no audio track" }
        val rate = AnimationClock.frameRate(page, AnimationClock.WHOLE_PAGE)
        val frames = maxOf(AnimationClock.length(page, AnimationClock.WHOLE_PAGE), MediaTracks.extent(page, rate)).coerceAtLeast(1)
        AudioMix.streamWav(page, rate, 0, frames, output)
    }

    /** The times (ms) New from video takes frames at: [frameRate] a second from [fromMs] up to [toMs]. */
    fun frameTimes(fromMs: Long, toMs: Long, frameRate: Int, maxFrames: Int = AnimationClock.MAX_FRAMES): List<Long> {
        val rate = frameRate.coerceIn(1, 60)
        if (toMs <= fromMs) return listOf(fromMs)
        val count = ((toMs - fromMs) * rate / 1000L).toInt().coerceIn(1, maxFrames)
        return List(count) { fromMs + it * 1000L / rate }
    }

    /**
     * The times New from video takes from a video [durationMs] long: [frameTimes] with the start kept
     * on a frame the video has, so a start at or past its end takes its last frame.
     */
    fun videoFrameTimes(fromMs: Long, toMs: Long, durationMs: Long, frameRate: Int): List<Long> {
        val last = (durationMs - 1000L / frameRate.coerceIn(1, 60)).coerceAtLeast(0L)
        val from = fromMs.coerceIn(0L, last)
        return frameTimes(from, toMs.coerceIn(from, durationMs.coerceAtLeast(from)), frameRate)
    }

    /**
     * A page for New from video: [width] × [height] paper and one animation folder at [frameRate]
     * whose cels are [frames] in order; a null frame (the same as the one before) lengthens the cel before it.
     */
    fun videoPage(width: Int, height: Int, frameRate: Int, frames: List<RasterTileSurfaceRef?>, names: AnimationNames): InkPage {
        require(frames.firstOrNull() != null) { "The video gave no frames" }
        val folderId = UUID.randomUUID().toString()
        val layers = ArrayList<InkLayer>()
        val cels = ArrayList<AnimationCel>()
        frames.forEachIndexed { index, ref ->
            if (ref == null && cels.last().frames < MAX_CEL_FRAMES) { cels[cels.lastIndex] = cels.last().copy(frames = cels.last().frames + 1); return@forEachIndexed }
            val layer = InkLayer(name = "${names.cel} ${cels.size + 1}", parentId = folderId, visible = index == 0, rasterTileSurface = ref ?: frames.take(index).last { it != null })
            layers += layer
            cels += AnimationCel(layer.id, 1)
        }
        layers += InkLayer(id = folderId, name = names.folder, role = LayerRole.FOLDER,
            animation = AnimationFolder(frameRate = frameRate.coerceIn(1, 60), cels = cels, current = cels.first().layerId))
        return InkPage(width = width.toFloat(), height = height.toFloat(), background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            layers = defaultInkLayers().filter { it.role == LayerRole.BACKGROUND } + layers)
    }
}
