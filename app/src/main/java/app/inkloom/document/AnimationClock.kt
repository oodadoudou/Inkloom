package app.inkloom.document

import kotlinx.serialization.Serializable

/** CSP's project frame rate and play length for playing the whole page; unset, both follow the animation. */
@Serializable
data class PageTimeline(val frameRate: Int = 12, val frames: Int = 24)

/** What one frame of playback shows: each animation folder's cel, each keyframed layer's pose, and the camera. */
data class FrameState(val cels: Map<String, String> = emptyMap(), val poses: Map<String, LayerPose> = emptyMap(), val camera: CameraPose? = null,
    /** Unlinked layer masks' own poses (CSP's mask keyframes). */
    val maskPoses: Map<String, LayerPose> = emptyMap(),
    /** Each movie image's source time in ms ([MediaTracks.movieTimes]), -1 where it shows nothing. */
    val movieTimes: Map<String, Long> = emptyMap())

/** [frames] frames in a row that look the same. */
data class FrameRun(val state: FrameState, val frames: Int)

/**
 * The page clock: one frame count that every animation folder plays against, each at its own cel
 * durations and looping, with keyframes and the camera sampled on the same frames. A clip is one
 * animation folder's ID, or [WHOLE_PAGE] for every folder at once.
 */
object AnimationClock {
    const val WHOLE_PAGE = "*page"
    const val MAX_FRAMES = 2400

    fun folders(page: InkPage): List<InkLayer> = page.layers.filter { it.animation != null }

    private fun clipFolders(page: InkPage, clip: String): List<InkLayer> =
        if (clip == WHOLE_PAGE) folders(page) else listOfNotNull(page.layers.firstOrNull { it.id == clip && it.animation != null })

    /** The folder's cels in play order, without cels whose layer is gone; frames with no cel stay, showing nothing. */
    fun playable(page: InkPage, folder: AnimationFolder): List<AnimationCel> {
        val ids = page.layers.mapTo(hashSetOf()) { it.id }
        return folder.played.filter { it.isEmpty || it.layerId in ids }
    }

    /** The cel showing at [frame] of [cels] played in a loop. */
    fun celAt(cels: List<AnimationCel>, frame: Int): AnimationCel? {
        val total = cels.sumOf { it.frames }
        if (total <= 0) return null
        var remaining = frame.mod(total)
        cels.forEach { cel -> if (remaining < cel.frames) return cel; remaining -= cel.frames }
        return cels.last()
    }

    /** One past the last layer or camera keyframe; 0 without keys. */
    fun keyExtent(page: InkPage): Int = maxOf(page.layers.maxOfOrNull { layer -> layer.motion?.keys?.maxOfOrNull { it.frame + 1 } ?: 0 } ?: 0,
        page.camera?.keys?.maxOfOrNull { it.frame + 1 } ?: 0)

    fun hasMotion(page: InkPage): Boolean = keyExtent(page) > 0

    fun frameRate(page: InkPage, clip: String): Int = (if (clip == WHOLE_PAGE) page.timeline?.frameRate ?: folders(page).firstOrNull()?.animation?.frameRate
        else clipFolders(page, clip).firstOrNull()?.animation?.frameRate)?.coerceIn(1, 60) ?: 12

    /**
     * The clip's length in frames. The whole page: the page timeline's length when it is set, otherwise
     * the longest folder's loop or the last keyframe, whichever is later. One folder: its loop, run on
     * to the last keyframe and, once anything is keyframed, to the page timeline's length. A folder
     * clip with no cels has none.
     */
    fun length(page: InkPage, clip: String): Int {
        val loops = clipFolders(page, clip).map { folder -> playable(page, requireNotNull(folder.animation)).sumOf { it.frames } }
        val keys = keyExtent(page)
        val frames = if (clip == WHOLE_PAGE) page.timeline?.frames ?: maxOf(loops.maxOrNull() ?: 0, keys, MediaTracks.extent(page, frameRate(page, clip)))
            else loops.firstOrNull()?.takeIf { it > 0 }?.let { loop -> if (keys == 0) loop else maxOf(loop, keys, page.timeline?.frames ?: 0) } ?: 0
        return frames.coerceIn(0, MAX_FRAMES)
    }

    fun stateAt(page: InkPage, clip: String, frame: Int): FrameState {
        val cels = clipFolders(page, clip).mapNotNull { folder ->
            celAt(playable(page, requireNotNull(folder.animation)), frame)?.let { folder.id to it.layerId }
        }.toMap()
        val poses = page.layers.mapNotNull { layer ->
            layer.motion?.takeIf { it.keys.isNotEmpty() }?.at(frame)?.takeIf { it != LayerPose.IDENTITY }?.let { layer.id to it }
        }.toMap()
        val camera = page.camera?.takeIf { it.keys.isNotEmpty() }?.at(frame)?.takeIf { it != CameraPose.IDENTITY }
        val maskPoses = page.layers.mapNotNull { layer -> layer.motion?.maskAt(frame)?.takeIf { it != LayerPose.IDENTITY }?.let { layer.id to it } }.toMap()
        return FrameState(cels, poses, camera, maskPoses, MediaTracks.movieTimes(page, frame, frameRate(page, clip)))
    }

    fun states(page: InkPage, clip: String): List<FrameState> = List(length(page, clip)) { stateAt(page, clip, it) }

    /** Frames in a row that look the same, joined. */
    fun runs(states: List<FrameState>): List<FrameRun> = buildList {
        states.forEach { state -> if (lastOrNull()?.state == state) set(lastIndex, last().copy(frames = last().frames + 1)) else add(FrameRun(state, 1)) }
    }

    /** The page as it looks at [state]: the chosen cels shown and keyframed opacity applied (moves are applied when rendering). */
    fun pageAt(page: InkPage, state: FrameState): InkPage {
        val shown = state.cels.entries.fold(page) { current, (folderId, celId) -> AnimationEdits.show(current, folderId, celId) }
        if (state.poses.values.all { it.opacity >= 1f }) return shown
        return shown.copy(layers = shown.layers.map { layer ->
            state.poses[layer.id]?.let { layer.copy(opacity = (layer.opacity * it.opacity).coerceIn(0f, 1f)) } ?: layer
        })
    }

    /** Hundredths of a second for each run at [frameRate], with rounding carried so the total stays right. */
    fun delaysCentiseconds(runs: List<FrameRun>, frameRate: Int): List<Int> {
        var carry = 0.0
        return runs.map { run ->
            val exact = run.frames * 100.0 / frameRate.coerceAtLeast(1) + carry
            val delay = Math.round(exact).toInt().coerceAtLeast(2)
            carry = exact - delay
            delay
        }
    }
}
