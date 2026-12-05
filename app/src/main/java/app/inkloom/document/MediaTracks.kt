package app.inkloom.document

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.ceil

/**
 * CSP's audio layer on the timeline: [assetPath]'s sound from [inMs] for [lengthMs], starting at
 * timeline frame [startFrame] (from 0), at [volume] (0 silent to 1 full).
 */
@Serializable
data class AudioClip(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val assetPath: String,
    val sourceMs: Long,
    val startFrame: Int = 0,
    val inMs: Long = 0L,
    val lengthMs: Long = sourceMs,
    val volume: Float = 1f,
    val muted: Boolean = false,
    /** The audio layer (track) the clip is on; null is a track of its own, keyed by [id]. A split keeps both halves on one track. */
    val trackId: String? = null,
    /** The audio layer's volume keyframes (AudioVolumeKeys); empty, the layer plays at [volume]. */
    val volumeKeys: List<VolumeKey> = emptyList(),
) {
    init { require(sourceMs > 0L && inMs >= 0L && lengthMs > 0L && inMs + lengthMs <= sourceMs) { "The clip lies outside its sound" } }

    val track: String get() = trackId ?: id
}

/** CSP's movie layer: the movie at [assetPath] from [inMs] for [lengthMs], its first shown frame at timeline frame [startFrame]. */
@Serializable
data class MovieSource(
    val assetPath: String,
    val sourceMs: Long,
    val startFrame: Int = 0,
    val inMs: Long = 0L,
    val lengthMs: Long = sourceMs,
) {
    init { require(sourceMs > 0L && inMs >= 0L && lengthMs > 0L && inMs + lengthMs <= sourceMs) { "The clip lies outside its movie" } }
}

/** Timing of audio and movie clips against the timeline's frames. */
object MediaTracks {
    /** The time in the source (ms) that plays at timeline [frame], or null outside the clip. */
    fun sourceMsAt(startFrame: Int, inMs: Long, lengthMs: Long, frame: Int, frameRate: Int): Long? {
        val into = (frame - startFrame) * 1000L / frameRate.coerceIn(1, 60)
        return if (frame < startFrame || into >= lengthMs) null else inMs + into
    }

    fun sourceMsAt(clip: AudioClip, frame: Int, frameRate: Int) = sourceMsAt(clip.startFrame, clip.inMs, clip.lengthMs, frame, frameRate)
    fun sourceMsAt(movie: MovieSource, frame: Int, frameRate: Int) = sourceMsAt(movie.startFrame, movie.inMs, movie.lengthMs, frame, frameRate)

    /** One past the last frame a clip of [lengthMs] starting at [startFrame] covers. */
    fun endFrame(startFrame: Int, lengthMs: Long, frameRate: Int): Int = startFrame + ceil(lengthMs * frameRate.coerceIn(1, 60) / 1000.0).toInt()

    fun movies(page: InkPage): List<PageElement.Image> = page.elements.filterIsInstance<PageElement.Image>().filter { it.movie != null }

    /** One past the last frame any audio or movie clip reaches; 0 without them. */
    fun extent(page: InkPage, frameRate: Int): Int = maxOf(
        page.audioTracks.maxOfOrNull { endFrame(it.startFrame, it.lengthMs, frameRate) } ?: 0,
        movies(page).maxOfOrNull { image -> image.movie!!.let { endFrame(it.startFrame, it.lengthMs, frameRate) } } ?: 0,
    )

    /** Each movie image's source time at [frame], -1 where its clip shows nothing. */
    fun movieTimes(page: InkPage, frame: Int, frameRate: Int): Map<String, Long> =
        movies(page).associate { it.id to (sourceMsAt(it.movie!!, frame, frameRate) ?: -1L) }

    fun assetPaths(page: InkPage): List<String> = page.audioTracks.map { it.assetPath } + movies(page).map { it.movie!!.assetPath }

    /** The sound and movie files [before] uses and [after] no longer does: undo needs them kept. */
    fun removedAssetPaths(before: InkPage, after: InkPage): List<String> = (assetPaths(before) - assetPaths(after).toSet()).distinct()

    /** [clip] moved to start at [frame] (not before the first frame). */
    fun moved(clip: AudioClip, frame: Int): AudioClip = clip.copy(startFrame = frame.coerceAtLeast(0))

    /** [clip] with its start trimmed to [inMs] in the source, keeping its end where it was. */
    fun trimmedIn(clip: AudioClip, inMs: Long): AudioClip {
        val end = clip.inMs + clip.lengthMs
        val newIn = inMs.coerceIn(0L, (end - MIN_LENGTH_MS).coerceAtLeast(0L))
        return clip.copy(inMs = newIn, lengthMs = end - newIn)
    }

    /** [clip] played for [lengthMs], within what is left of its sound. */
    fun withLength(clip: AudioClip, lengthMs: Long): AudioClip = clip.copy(lengthMs = clampedLength(lengthMs, clip.sourceMs - clip.inMs))

    /** [lengthMs] within [available], at least [MIN_LENGTH_MS] where the sound is that long. */
    fun clampedLength(lengthMs: Long, available: Long): Long = lengthMs.coerceIn(minOf(MIN_LENGTH_MS, available), available)

    /** The latest In a clip of a [sourceMs] sound or movie can take; 0 when it is too short to trim. */
    fun lastIn(sourceMs: Long): Long = (sourceMs - MIN_LENGTH_MS).coerceAtLeast(0L)

    /** Whether a Length can be chosen out of [available] ms: only when there is more than the shortest. */
    fun lengthAdjustable(available: Long): Boolean = available > MIN_LENGTH_MS

    /** [movie] with its start trimmed to [inMs], keeping its end where it was. */
    fun trimmedIn(movie: MovieSource, inMs: Long): MovieSource {
        val end = movie.inMs + movie.lengthMs
        val newIn = inMs.coerceIn(0L, (end - MIN_LENGTH_MS).coerceAtLeast(0L))
        return movie.copy(inMs = newIn, lengthMs = end - newIn)
    }

    /** [movie] played for [lengthMs], within what is left of it. */
    fun withLength(movie: MovieSource, lengthMs: Long): MovieSource = movie.copy(lengthMs = clampedLength(lengthMs, movie.sourceMs - movie.inMs))

    fun update(page: InkPage, clipId: String, change: (AudioClip) -> AudioClip): InkPage =
        page.copy(audioTracks = page.audioTracks.map { if (it.id == clipId) change(it) else it })

    fun updateMovie(page: InkPage, elementId: String, change: (MovieSource) -> MovieSource): InkPage =
        page.copy(elements = page.elements.map { if (it is PageElement.Image && it.id == elementId && it.movie != null) it.copy(movie = change(it.movie)) else it })

    const val MIN_LENGTH_MS = 50L
}

/** Page edits that bring sound and movies in. */
object MediaImports {
    /** [page] with [clip] added as a new audio track. */
    fun addAudio(page: InkPage, clip: AudioClip): InkPage = page.copy(audioTracks = page.audioTracks + clip)

    /**
     * [page] with a new movie layer named [name] above [targetId] (the top when it is gone), holding
     * the movie fitted to the page and centred; [posterPath] is its first frame, [width] × [height] its size.
     */
    fun addMovieLayer(page: InkPage, targetId: String?, name: String, posterPath: String, movie: MovieSource, width: Int, height: Int): InkPage {
        val target = page.layers.indexOfFirst { it.id == targetId }.takeIf { it >= 0 } ?: page.layers.lastIndex
        val parent = page.layers.getOrNull(target)?.parentId?.takeIf { id -> page.layers.any { it.id == id && it.animation == null } }
        val layer = InkLayer(name = name, parentId = parent)
        val scale = minOf(page.width / width.coerceAtLeast(1), page.height / height.coerceAtLeast(1))
        val w = width * scale; val h = height * scale
        val image = PageElement.Image(x = (page.width - w) / 2f / page.width, y = (page.height - h) / 2f / page.height, width = w, height = h,
            layerId = layer.id, assetPath = posterPath, cornerRadius = 0f, movie = movie)
        val layers = page.layers.toMutableList().apply { add(target + 1, layer) }
        return page.copy(layers = layers, elements = page.elements + image)
    }
}
