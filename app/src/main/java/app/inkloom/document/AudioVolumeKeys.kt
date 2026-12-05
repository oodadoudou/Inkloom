package app.inkloom.document

import kotlinx.serialization.Serializable

/** A volume keyframe of an audio layer: the volume (0..1) at a timeline frame. */
@Serializable
data class VolumeKey(val frame: Int, val volume: Float)

/**
 * CSP's volume keyframes on an audio layer: once a layer has keyframes its volume comes from them,
 * held before the first and after the last and mixed linearly between two. The keyframes belong to
 * the layer (track), so every clip of the track carries the same list.
 */
object AudioVolumeKeys {
    /** The volume of [clip] at timeline [frame] (fractions mix between frames). */
    fun volumeAt(clip: AudioClip, frame: Double): Float = volumeAt(clip.volumeKeys, clip.volume, frame)

    fun volumeAt(keys: List<VolumeKey>, base: Float, frame: Double): Float {
        if (keys.isEmpty()) return base.coerceIn(0f, 1f)
        val next = keys.indexOfFirst { it.frame > frame }
        val volume = when {
            next == 0 -> keys.first().volume
            next < 0 -> keys.last().volume
            else -> {
                val from = keys[next - 1]; val to = keys[next]
                val t = ((frame - from.frame) / (to.frame - from.frame).coerceAtLeast(1)).toFloat()
                from.volume + (to.volume - from.volume) * t
            }
        }
        return volume.coerceIn(0f, 1f)
    }

    /** False when [clip] is silent everywhere: muted, or no volume anywhere. */
    fun heard(clip: AudioClip): Boolean =
        !clip.muted && if (clip.volumeKeys.isEmpty()) clip.volume > 0f else clip.volumeKeys.any { it.volume > 0f }

    /** The keyframes of the audio layer [track]. */
    fun keys(page: InkPage, track: String): List<VolumeKey> =
        page.audioTracks.firstOrNull { it.track == track }?.volumeKeys.orEmpty()

    fun keyAt(page: InkPage, track: String, frame: Int): VolumeKey? = keys(page, track).firstOrNull { it.frame == frame }

    /** The keyframe frame before [frame], or null. */
    fun previous(page: InkPage, track: String, frame: Int): Int? = keys(page, track).lastOrNull { it.frame < frame }?.frame

    /** The keyframe frame after [frame], or null. */
    fun next(page: InkPage, track: String, frame: Int): Int? = keys(page, track).firstOrNull { it.frame > frame }?.frame

    /** Adds a keyframe at [frame] holding the volume heard there, or deletes the one there. */
    fun toggle(page: InkPage, track: String, frame: Int): InkPage? {
        val clip = page.audioTracks.firstOrNull { it.track == track } ?: return null
        val keys = clip.volumeKeys
        val next = if (keys.any { it.frame == frame }) keys.filter { it.frame != frame }
        else Keyframes.with(keys, VolumeKey(frame.coerceAtLeast(0), volumeAt(clip, frame.toDouble()))) { it.frame }
        return withKeys(page, track, next)
    }

    /**
     * The layer's Volume set to [volume] at [frame]: without keyframes the layer's volume; with them,
     * the keyframe at [frame], added when there is none, as CSP keys a changed value.
     */
    fun set(page: InkPage, track: String, frame: Int, volume: Float): InkPage? {
        val keys = keys(page, track)
        if (keys.isEmpty()) return MediaClipEdits.setTrackVolume(page, track, volume)
        return withKeys(page, track, Keyframes.with(keys, VolumeKey(frame.coerceAtLeast(0), volume.coerceIn(0f, 1f))) { it.frame })
    }

    private fun withKeys(page: InkPage, track: String, keys: List<VolumeKey>): InkPage =
        page.copy(audioTracks = page.audioTracks.map { if (it.track == track) it.copy(volumeKeys = keys) else it })
}
