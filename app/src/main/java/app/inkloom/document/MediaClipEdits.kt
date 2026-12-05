package app.inkloom.document

import java.util.UUID
import kotlin.math.ceil
import kotlin.math.floor

/**
 * CSP's timeline editing of audio and movie clips on the frame grid: move a clip, trim either end
 * (the other end stays where it is on the timeline), split at a frame and merge a split back; and
 * the audio layer's volume, mute, name and delete, which act on every clip of its track.
 */
object MediaClipEdits {
    private fun ms(frames: Int, rate: Int): Long = frames * 1000L / rate.coerceIn(1, 60)

    /** The audio layers of [page] in order, each with its clips. */
    fun audioTracks(page: InkPage): List<List<AudioClip>> = page.audioTracks.groupBy { it.track }.values.toList()

    // Audio clips.

    fun moveAudio(page: InkPage, clipId: String, startFrame: Int): InkPage = MediaTracks.update(page, clipId) { MediaTracks.moved(it, startFrame) }

    /** The clip's start dragged by [frames]: more or less of the sound is played, its end stays on the same frame. */
    fun trimAudioStart(page: InkPage, clipId: String, frames: Int, rate: Int): InkPage = MediaTracks.update(page, clipId) { clip ->
        val (start, inMs, length) = trimmedStart(clip.startFrame, clip.inMs, clip.lengthMs, frames, rate)
        clip.copy(startFrame = start, inMs = inMs, lengthMs = length)
    }

    /** The clip's end dragged by [frames], within its sound. */
    fun trimAudioEnd(page: InkPage, clipId: String, frames: Int, rate: Int): InkPage = MediaTracks.update(page, clipId) { clip ->
        clip.copy(lengthMs = MediaTracks.clampedLength(clip.lengthMs + ms(frames, rate), clip.sourceMs - clip.inMs))
    }

    /** The clip split in two at timeline [frame]; null when the frame is not inside it with room on both sides. */
    fun splitAudio(page: InkPage, clipId: String, frame: Int, rate: Int): InkPage? {
        val clip = page.audioTracks.firstOrNull { it.id == clipId } ?: return null
        val cut = cutAt(clip.startFrame, clip.lengthMs, frame, rate) ?: return null
        val first = clip.copy(lengthMs = cut, trackId = clip.track)
        val second = clip.copy(id = UUID.randomUUID().toString(), startFrame = frame, inMs = clip.inMs + cut, lengthMs = clip.lengthMs - cut, trackId = clip.track)
        return page.copy(audioTracks = page.audioTracks.flatMap { if (it.id == clipId) listOf(first, second) else listOf(it) })
    }

    /** The clip on the same track that carries on from [clip] in its sound and on the timeline, as a split leaves it. */
    fun audioMergeable(page: InkPage, clip: AudioClip, rate: Int): AudioClip? = page.audioTracks.firstOrNull { next ->
        next.id != clip.id && next.track == clip.track && next.assetPath == clip.assetPath && next.inMs == clip.inMs + clip.lengthMs &&
            next.startFrame == MediaTracks.endFrame(clip.startFrame, clip.lengthMs, rate)
    }

    /** The clip joined with the one after it (see [audioMergeable]); null when there is none. */
    fun mergeAudio(page: InkPage, clipId: String, rate: Int): InkPage? {
        val clip = page.audioTracks.firstOrNull { it.id == clipId } ?: return null
        val next = audioMergeable(page, clip, rate) ?: return null
        return page.copy(audioTracks = page.audioTracks.mapNotNull { when (it.id) {
            clip.id -> it.copy(lengthMs = next.inMs + next.lengthMs - clip.inMs)
            next.id -> null
            else -> it
        } })
    }

    fun deleteAudio(page: InkPage, clipId: String): InkPage = page.copy(audioTracks = page.audioTracks.filterNot { it.id == clipId })

    // Audio layers (tracks).

    private fun track(page: InkPage, track: String, change: (AudioClip) -> AudioClip): InkPage =
        page.copy(audioTracks = page.audioTracks.map { if (it.track == track) change(it) else it })

    fun setTrackMuted(page: InkPage, track: String, muted: Boolean) = track(page, track) { it.copy(muted = muted) }
    fun setTrackVolume(page: InkPage, track: String, volume: Float) = track(page, track) { it.copy(volume = volume.coerceIn(0f, 1f)) }
    fun renameTrack(page: InkPage, track: String, name: String): InkPage? = name.trim().takeIf { it.isNotEmpty() }?.let { n -> track(page, track) { it.copy(name = n) } }
    fun deleteTrack(page: InkPage, track: String): InkPage = page.copy(audioTracks = page.audioTracks.filterNot { it.track == track })

    // Movie clips (movie images).

    private fun movie(page: InkPage, id: String): PageElement.Image? = page.elements.firstOrNull { it.id == id } as? PageElement.Image

    fun moveMovie(page: InkPage, imageId: String, startFrame: Int): InkPage = MediaTracks.updateMovie(page, imageId) { it.copy(startFrame = startFrame.coerceAtLeast(0)) }

    fun trimMovieStart(page: InkPage, imageId: String, frames: Int, rate: Int): InkPage = MediaTracks.updateMovie(page, imageId) { m ->
        val (start, inMs, length) = trimmedStart(m.startFrame, m.inMs, m.lengthMs, frames, rate)
        m.copy(startFrame = start, inMs = inMs, lengthMs = length)
    }

    fun trimMovieEnd(page: InkPage, imageId: String, frames: Int, rate: Int): InkPage = MediaTracks.updateMovie(page, imageId) { m ->
        m.copy(lengthMs = MediaTracks.clampedLength(m.lengthMs + ms(frames, rate), m.sourceMs - m.inMs))
    }

    /** The movie split at [frame] into two movie images on its layer. */
    fun splitMovie(page: InkPage, imageId: String, frame: Int, rate: Int): InkPage? {
        val image = movie(page, imageId) ?: return null
        val m = image.movie ?: return null
        val cut = cutAt(m.startFrame, m.lengthMs, frame, rate) ?: return null
        val first = image.copy(movie = m.copy(lengthMs = cut))
        val second = image.copy(id = UUID.randomUUID().toString(), movie = m.copy(startFrame = frame, inMs = m.inMs + cut, lengthMs = m.lengthMs - cut))
        return page.copy(elements = page.elements.flatMap { if (it.id == imageId) listOf(first, second) else listOf(it) })
    }

    fun movieMergeable(page: InkPage, image: PageElement.Image, rate: Int): PageElement.Image? {
        val m = image.movie ?: return null
        return MediaTracks.movies(page).firstOrNull { next ->
            val n = next.movie!!
            next.id != image.id && next.layerId == image.layerId && n.assetPath == m.assetPath && n.inMs == m.inMs + m.lengthMs &&
                n.startFrame == MediaTracks.endFrame(m.startFrame, m.lengthMs, rate)
        }
    }

    fun mergeMovie(page: InkPage, imageId: String, rate: Int): InkPage? {
        val image = movie(page, imageId) ?: return null
        val next = movieMergeable(page, image, rate) ?: return null
        val end = next.movie!!.let { it.inMs + it.lengthMs }
        return page.copy(elements = page.elements.mapNotNull { when (it.id) {
            image.id -> image.copy(movie = image.movie!!.let { m -> m.copy(lengthMs = end - m.inMs) })
            next.id -> null
            else -> it
        } })
    }

    fun deleteMovie(page: InkPage, imageId: String): InkPage = page.copy(elements = page.elements.filterNot { it.id == imageId })

    // Shared timing.

    /** A clip's start moved by [frames] keeping its end frame: (start frame, in, length). */
    private fun trimmedStart(startFrame: Int, inMs: Long, lengthMs: Long, frames: Int, rate: Int): Triple<Int, Long, Long> {
        val r = rate.coerceIn(1, 60)
        val earliest = maxOf(-startFrame, -floor(inMs * r / 1000.0).toInt())
        val latest = floor((lengthMs - MediaTracks.MIN_LENGTH_MS) * r / 1000.0).toInt().coerceAtLeast(0)
        val d = frames.coerceIn(minOf(earliest, 0), latest)
        // Rounded up, so the shorter or longer clip still ends on the frame it ended on.
        val newIn = (inMs + ceil(d * 1000.0 / r).toLong()).coerceAtLeast(0L)
        // The end stays put; [latest] already keeps the shortest length where the clip is that long.
        return Triple(startFrame + d, newIn, inMs + lengthMs - newIn)
    }

    /** Ms into a clip at timeline [frame], when both halves keep at least the shortest length. */
    private fun cutAt(startFrame: Int, lengthMs: Long, frame: Int, rate: Int): Long? {
        if (frame <= startFrame) return null
        val cut = ms(frame - startFrame, rate)
        return cut.takeIf { it >= MediaTracks.MIN_LENGTH_MS && lengthMs - it >= MediaTracks.MIN_LENGTH_MS }
    }

    /** The frame width a clip of [lengthMs] covers, at least one frame. */
    fun frames(lengthMs: Long, rate: Int): Int = ceil(lengthMs * rate.coerceIn(1, 60) / 1000.0).toInt().coerceAtLeast(1)
}
