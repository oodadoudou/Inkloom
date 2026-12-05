package app.inkloom.document

import kotlinx.serialization.Serializable

/**
 * CSP's Timeline palette transport, kept with the page: the current frame (null until one is
 * chosen, then the shown cel's frame), the start and end frame handles (null end: the last frame)
 * and Loop play, on as before so old pages play as they did.
 */
@Serializable
data class AnimationTransport(val frame: Int? = null, val start: Int = 0, val end: Int? = null, val loop: Boolean = true,
    /** CSP's Playback settings › Render 2D camera: playback shows the camera's framing. */
    val renderCamera: Boolean = true,
    /** CSP's Show camera path: the camera's centre over every frame, drawn on the canvas. */
    val showCameraPath: Boolean = false,
    /** CSP's field guide: the camera frame drawn at its keyframes or at every frame. */
    val fieldGuide: CameraFieldGuide = CameraFieldGuide.OFF,
    /** CSP's Timeline > Enable timeline: off, every cel of an animation folder shows and the tracks cannot be edited. */
    val timelineEnabled: Boolean = true)

/** Where the camera's field guides show. */
@kotlinx.serialization.Serializable
enum class CameraFieldGuide { OFF, KEYFRAMES, ALL_FRAMES }

/** Frames of the page's timeline: every animation folder is a track over the same frames. */
object AnimationFrames {
    /** The last frame any track reaches, from 0. */
    fun lastFrame(page: InkPage): Int =
        (maxOf(AnimationClock.folders(page).maxOfOrNull { it.animation?.totalFrames ?: 0 } ?: 0,
            AnimationClock.length(page, AnimationClock.WHOLE_PAGE)) - 1).coerceAtLeast(0)

    fun start(page: InkPage): Int = page.transport.start.coerceIn(0, lastFrame(page))

    fun end(page: InkPage): Int = (page.transport.end ?: lastFrame(page)).coerceIn(start(page), lastFrame(page))

    /** The current frame; before one is chosen, the first frame of the cel the first track shows. */
    fun current(page: InkPage): Int {
        page.transport.frame?.let { return it.coerceIn(0, lastFrame(page)) }
        val folder = AnimationClock.folders(page).mapNotNull { it.animation }.firstOrNull { it.current != null } ?: return 0
        return startOf(folder, folder.cels.indexOfFirst { it.layerId == folder.current }.coerceAtLeast(0))
    }

    /** The first frame of the timeline entry at [index]. */
    fun startOf(folder: AnimationFolder, index: Int): Int = folder.cels.take(index.coerceAtLeast(0)).sumOf { it.frames }

    /** The timeline entry showing at [frame]; null past the track's end, where nothing shows. */
    fun entryAt(folder: AnimationFolder, frame: Int): Int? {
        if (frame < 0) return null
        var rest = frame
        folder.cels.forEachIndexed { index, cel -> if (rest < cel.frames) return index; rest -= cel.frames }
        return null
    }

    /** The cel each track shows at [frame], or [AnimationCel.EMPTY] where it shows nothing. */
    fun celAt(folder: AnimationFolder, frame: Int): String =
        entryAt(folder, frame)?.let { folder.cels[it].layerId } ?: AnimationCel.EMPTY

    /** Selects [frame]: every track shows its cel there and nothing where it has none. */
    fun goTo(page: InkPage, frame: Int): InkPage {
        val at = frame.coerceIn(0, lastFrame(page))
        if (!page.transport.timelineEnabled) return page.copy(transport = page.transport.copy(frame = at))
        val shown = AnimationClock.folders(page).fold(page) { current, folder ->
            AnimationEdits.show(current, folder.id, celAt(requireNotNull(folder.animation), at))
        }
        return shown.copy(transport = shown.transport.copy(frame = at))
    }

    /** CSP's Go to previous / next frame: the frame [by] away, held at the first and last frame. */
    fun step(page: InkPage, by: Int): InkPage = goTo(page, current(page) + by)

    fun goToStart(page: InkPage): InkPage = goTo(page, start(page))

    fun goToEnd(page: InkPage): InkPage = goTo(page, end(page))

    fun toggleLoop(page: InkPage): InkPage = page.copy(transport = page.transport.copy(loop = !page.transport.loop))

    /** Drags the start handle; it stays at or before the end. */
    fun setStart(page: InkPage, frame: Int): InkPage = page.copy(transport = page.transport.copy(start = frame.coerceIn(0, end(page))))

    /** Drags the end handle; at the last frame it follows the timeline as it grows. */
    fun setEnd(page: InkPage, frame: Int): InkPage {
        val last = lastFrame(page)
        val end = frame.coerceIn(start(page), last)
        return page.copy(transport = page.transport.copy(end = end.takeIf { it < last }))
    }

    /** The frame playback shows after [frame]: within the start and end handles, back to the start with Loop play, else null (stop). */
    fun nextPlayed(page: InkPage, frame: Int): Int? {
        val start = start(page)
        val end = end(page)
        return when {
            frame < start || frame > end -> start
            frame < end -> frame + 1
            page.transport.loop -> start
            else -> null
        }
    }
}

/** CSP's Animation > Timeline > Enable timeline. */
object AnimationTimelineSwitch {
    /** Off: every cel of every animation folder shows; on again: the current frame's cels only. */
    fun toggle(page: InkPage): InkPage {
        val on = !page.transport.timelineEnabled
        val switched = page.copy(transport = page.transport.copy(timelineEnabled = on))
        if (on) return AnimationFrames.goTo(switched, AnimationFrames.current(page))
        val folders = page.layers.filter { it.animation != null }.mapTo(hashSetOf()) { it.id }
        return switched.copy(layers = switched.layers.map { if (it.parentId in folders) it.copy(visible = true) else it })
    }
}
