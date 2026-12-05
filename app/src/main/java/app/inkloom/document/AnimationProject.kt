package app.inkloom.document

import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

/** An area of the page in fractions: left, top, right, bottom. */
@Serializable
data class PageArea(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val isWhole: Boolean get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f
}

/** CSP's Playback time display: frames, seconds + frames, or timecode. */
@Serializable
enum class PlaybackTimeDisplay { FRAMES, SECONDS_FRAMES, TIMECODE }

/**
 * CSP's animation project settings for a page: the output frame (what exports show; the page itself is
 * the overflow frame around it), the title-safe area inside it, how playback time shows, and whether
 * frames count from 0 or 1.
 */
@Serializable
data class AnimationProject(
    val outputFrame: PageArea = PageArea(),
    val titleSafe: PageArea? = null,
    val playbackTime: PlaybackTimeDisplay = PlaybackTimeDisplay.FRAMES,
    val startFrame: Int = 1,
) {
    /** A frame (from 0) as the timeline shows it. */
    fun frameLabel(frame: Int, rate: Int): String {
        val shown = frame + startFrame
        val fps = rate.coerceAtLeast(1)
        return when (playbackTime) {
            PlaybackTimeDisplay.FRAMES -> "$shown"
            PlaybackTimeDisplay.SECONDS_FRAMES -> "${frame / fps}+${frame % fps + startFrame}"
            PlaybackTimeDisplay.TIMECODE -> "%02d:%02d:%02d".format(frame / fps / 60, frame / fps % 60, frame % fps + startFrame)
        }
    }
}

/** A CSP timeline label: a note on a frame of the whole timeline. */
@Serializable
data class TimelineLabel(val frame: Int, val text: String)

/** A CSP track label on one animation folder's track: from [frame] for [length] frames (1 is a frame label). */
@Serializable
data class TrackLabel(val frame: Int, val text: String, val length: Int = 1, val kind: TrackLabelKind = TrackLabelKind.TEXT) {
    /** What the track shows: the text, or the inbetween mark. */
    val shown: String get() = when (kind) { TrackLabelKind.TEXT -> text; TrackLabelKind.INBETWEEN_OPEN -> "○"; TrackLabelKind.INBETWEEN_FILLED -> "●" }
}

/** CSP's track label kinds: text, or an inbetween mark (open ○ or filled ●) on a frame. */
@Serializable
enum class TrackLabelKind { TEXT, INBETWEEN_OPEN, INBETWEEN_FILLED }

/** One of the page's timelines (CSP's Manage timeline): its name and, for each animation folder, its cels. */
@Serializable
data class StoredTimeline(val id: String, val name: String, val cels: Map<String, List<AnimationCel>> = emptyMap(),
                          val frameRates: Map<String, Int> = emptyMap(),
                          /** Each folder's Split clip frames, which belong to this timeline's cels. */
                          val clipSplits: Map<String, List<Int>> = emptyMap())

/** The page's timelines: the one in use lives in the folders themselves; the others are stored. */
@Serializable
data class AnimationTimelines(val currentId: String = "main", val currentName: String = "Timeline 1", val others: List<StoredTimeline> = emptyList())

object AnimationTimelineEdits {
    /** Every timeline of the page as (id, name), the one in use first. */
    fun list(page: InkPage): List<Pair<String, String>> =
        listOf(page.timelines.currentId to page.timelines.currentName) + page.timelines.others.map { it.id to it.name }

    /** The timeline in use, captured from the folders. */
    private fun captured(page: InkPage): StoredTimeline = StoredTimeline(page.timelines.currentId, page.timelines.currentName,
        AnimationClock.folders(page).associate { it.id to it.animation!!.cels }, AnimationClock.folders(page).associate { it.id to it.animation!!.frameRate },
        AnimationClock.folders(page).filter { it.animation!!.clipSplits.isNotEmpty() }.associate { it.id to it.animation!!.clipSplits })

    /** Switches to timeline [id]: the folders take its cels and frame rates; the one in use is stored. */
    fun switchTo(page: InkPage, id: String): InkPage {
        if (id == page.timelines.currentId) return page
        val next = page.timelines.others.firstOrNull { it.id == id } ?: return page
        val stored = page.timelines.others.map { if (it.id == id) captured(page) else it }
        val switched = page.copy(layers = page.layers.map { layer ->
            val animation = layer.animation ?: return@map layer
            val cels = next.cels[layer.id].orEmpty()
            layer.copy(animation = animation.copy(cels = cels, frameRate = next.frameRates[layer.id] ?: animation.frameRate,
                current = cels.firstOrNull { !it.isEmpty }?.layerId, clipSplits = next.clipSplits[layer.id].orEmpty()))
        }, timelines = AnimationTimelines(next.id, next.name, stored), transport = page.transport.copy(frame = 0))
        return AnimationFrames.goTo(switched, 0)
    }

    /** CSP's New timeline: an empty timeline, switched to. */
    fun add(page: InkPage, name: String, id: String = java.util.UUID.randomUUID().toString()): InkPage =
        switchTo(page.copy(timelines = page.timelines.copy(others = page.timelines.others + StoredTimeline(id, name))), id)

    /** CSP's Duplicate timeline: the one in use copied under [name], switched to. */
    fun duplicate(page: InkPage, name: String, id: String = java.util.UUID.randomUUID().toString()): InkPage =
        switchTo(page.copy(timelines = page.timelines.copy(others = page.timelines.others + captured(page).copy(id = id, name = name))), id)

    fun rename(page: InkPage, id: String, name: String): InkPage = page.copy(timelines =
        if (id == page.timelines.currentId) page.timelines.copy(currentName = name)
        else page.timelines.copy(others = page.timelines.others.map { if (it.id == id) it.copy(name = name) else it }))

    /** CSP's Delete timeline; the last one stays. Deleting the one in use switches to the next. */
    fun delete(page: InkPage, id: String): InkPage {
        if (page.timelines.others.isEmpty()) return page
        if (id != page.timelines.currentId) return page.copy(timelines = page.timelines.copy(others = page.timelines.others.filterNot { it.id == id }))
        val switched = switchTo(page, page.timelines.others.first().id)
        return switched.copy(timelines = switched.timelines.copy(others = switched.timelines.others.filterNot { it.id == id }))
    }

    /** CSP's Move up / Move down in the timeline list, by position in [list]. */
    fun move(page: InkPage, id: String, by: Int): InkPage {
        val others = page.timelines.others.toMutableList()
        val index = others.indexOfFirst { it.id == id }
        if (index < 0) return page
        val target = (index + by).coerceIn(0, others.lastIndex)
        others.add(target, others.removeAt(index))
        return page.copy(timelines = page.timelines.copy(others = others))
    }

    /**
     * CSP's Change frame rate for every animation folder; with [keepTime] (Change total number of frames)
     * each cel's length scales so the animation runs as long as before.
     */
    fun changeFrameRate(page: InkPage, rate: Int, keepTime: Boolean): InkPage {
        val fps = rate.coerceIn(1, 60)
        val changed = page.copy(layers = page.layers.map { layer ->
            val animation = layer.animation ?: return@map layer
            val ratio = fps / animation.frameRate.toFloat()
            layer.copy(animation = animation.copy(frameRate = fps, cels = if (!keepTime) animation.cels else
                animation.cels.map { it.copy(frames = (it.frames * ratio).roundToInt().coerceIn(1, 240)) }))
        }, timeline = page.timeline?.copy(frameRate = fps))
        return if (keepTime) mediaKeptInTime(page, changed, fps) else changed
    }

    /**
     * Audio and movie clips, layer keyframes and camera keys (timed in the page timeline's frames) fall at the
     * same time at [fps], as the cels do. Keys that land on one frame keep the later one.
     */
    private fun mediaKeptInTime(before: InkPage, page: InkPage, fps: Int): InkPage {
        val ratio = fps / AnimationClock.frameRate(before, AnimationClock.WHOLE_PAGE).toFloat()
        if (ratio == 1f) return page
        fun frame(at: Int) = (at * ratio).roundToInt().coerceAtLeast(0)
        fun motionKeys(keys: List<MotionKey>) = keys.sortedBy { it.frame }.map { it.copy(frame = frame(it.frame)) }.associateBy { it.frame }.values.toList()
        return page.copy(
            layers = page.layers.map { layer ->
                val motion = layer.motion ?: return@map layer
                layer.copy(motion = motion.copy(keys = motionKeys(motion.keys), maskKeys = motionKeys(motion.maskKeys)))
            },
            camera = page.camera?.let { camera -> camera.copy(keys = camera.keys.sortedBy { it.frame }.map { it.copy(frame = frame(it.frame)) }.associateBy { it.frame }.values.toList()) },
            timeline = page.timeline?.let { it.copy(frames = frame(it.frames).coerceAtLeast(1)) },
            audioTracks = page.audioTracks.map { clip -> clip.copy(startFrame = frame(clip.startFrame), volumeKeys = clip.volumeKeys.map { it.copy(frame = frame(it.frame)) }) },
            elements = page.elements.map { element ->
                val movie = (element as? PageElement.Image)?.movie ?: return@map element
                element.copy(movie = movie.copy(startFrame = frame(movie.startFrame)))
            })
    }
}

/** Timeline and track labels. */
object AnimationLabels {
    /** CSP's Create timeline label: one per frame and no two alike; null when the text is taken. */
    fun createTimelineLabel(page: InkPage, frame: Int, text: String): InkPage? {
        val clean = text.trim().ifEmpty { return null }
        if (page.timelineLabels.any { it.text == clean && it.frame != frame }) return null
        return page.copy(timelineLabels = (page.timelineLabels.filterNot { it.frame == frame } + TimelineLabel(frame, clean)).sortedBy { it.frame })
    }

    fun deleteTimelineLabel(page: InkPage, frame: Int): InkPage = page.copy(timelineLabels = page.timelineLabels.filterNot { it.frame == frame })

    /** CSP's Create track label on [folderId] from [frame], over [length] frames with Range. */
    fun createTrackLabel(page: InkPage, folderId: String, frame: Int, text: String, length: Int = 1): InkPage =
        AnimationEdits.update(page, folderId) { folder ->
            folder.copy(labels = (folder.labels.filterNot { it.frame == frame } + TrackLabel(frame, text.trim(), length.coerceAtLeast(1))).sortedBy { it.frame })
        }

    /** Track labels from [from] on move [by] frames (inserted or deleted frames); a label on a deleted frame goes. */
    fun shiftTrackLabels(page: InkPage, folderId: String, from: Int, by: Int): InkPage = AnimationEdits.update(page, folderId) { folder ->
        folder.copy(labels = folder.labels.mapNotNull { label ->
            when {
                label.frame < from + minOf(by, 0) -> label
                by < 0 && label.frame < from -> null
                else -> label.copy(frame = label.frame + by)
            }
        })
    }

    /** Track labels on [frames] move [by] frames with their block; labels where the block lands give way. */
    fun moveTrackLabels(page: InkPage, folderId: String, frames: IntRange, by: Int): InkPage = AnimationEdits.update(page, folderId) { folder ->
        val (moving, staying) = folder.labels.partition { it.frame in frames }
        val landed = IntRange(frames.first + by, frames.last + by)
        folder.copy(labels = (staying.filterNot { it.frame in landed } + moving.map { it.copy(frame = it.frame + by) }).sortedBy { it.frame })
    }

    /** CSP's inbetween track label: the mark [kind] on [frame], in place of any label there. */
    fun createInbetween(page: InkPage, folderId: String, frame: Int, kind: TrackLabelKind): InkPage =
        AnimationEdits.update(page, folderId) { folder ->
            folder.copy(labels = (folder.labels.filterNot { frame in it.frame until it.frame + it.length } + TrackLabel(frame, "", 1, kind)).sortedBy { it.frame })
        }

    fun deleteTrackLabel(page: InkPage, folderId: String, frame: Int): InkPage =
        AnimationEdits.update(page, folderId) { folder -> folder.copy(labels = folder.labels.filterNot { frame in it.frame until it.frame + it.length }) }
}

/** CSP's Automatically extend clip length. */
object AnimationClipLength {
    /** [after] with its timeline's end moved out to its cels when [on] and the edit took them past it. */
    fun extended(before: InkPage, after: InkPage, on: Boolean): InkPage {
        val timeline = after.timeline ?: return after
        if (!on) return after
        val reach = (AnimationClock.folders(after).maxOfOrNull { it.animation?.totalFrames ?: 0 } ?: 0)
        val was = AnimationClock.folders(before).maxOfOrNull { it.animation?.totalFrames ?: 0 } ?: 0
        return if (reach > timeline.frames && reach > was) after.copy(timeline = timeline.copy(frames = reach.coerceAtMost(AnimationClock.MAX_FRAMES))) else after
    }
}
