package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkloom.document.AudioClip
import app.inkloom.document.InkPage
import app.inkloom.document.MediaTracks
import app.inkloom.document.MovieSource
import app.inkloom.document.PageElement
import app.inkloom.settings.MediaCommands
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** CSP's Play audio when moving frames, beside the playback settings. */
@Composable
internal fun PlayAudioWhenMovingRow(checked: Boolean, tr: (String, String) -> String) {
    StudioCheckRow(tr("Play audio when moving frames", "移动帧时播放音频"), checked, { MediaState.request(MediaCommands.PLAY_AUDIO_WHEN_MOVING) })
}

/** A value edited live on screen and kept as one undo step when the drag ends. */
@Composable
private fun DraftBar(label: String, value: Float, range: ClosedFloatingPointRange<Float>, format: (Float) -> String, step: Float, onDone: (Float) -> Unit) {
    var draft by remember(value) { mutableStateOf(value) }
    PropertyBar(label, draft, range, onValue = { draft = it }, onFinished = { if (draft != value) onDone(draft) }, format = format, step = step)
}

private fun seconds(ms: Float) = String.format(Locale.ROOT, "%.2f s", ms / 1000f)

/**
 * The timeline's audio tracks and movie layers ([MediaTracks]): where each starts (frames from 1),
 * the part of the sound or movie played, the volume and mute; Export animation > Audio.
 */
@Composable
internal fun MediaTrackRows(page: InkPage, frameRate: Int, onEdit: ((InkPage) -> InkPage?) -> Unit, tr: (String, String) -> String) {
    val movies = MediaTracks.movies(page)
    if (page.audioTracks.isEmpty() && movies.isEmpty()) return
    val lastFrame = (maxOf(app.inkloom.document.AnimationClock.length(page, app.inkloom.document.AnimationClock.WHOLE_PAGE), MediaTracks.extent(page, frameRate)) + frameRate * 10)
        .coerceAtMost(app.inkloom.document.AnimationClock.MAX_FRAMES).toFloat()
    if (page.audioTracks.isNotEmpty()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StudioSection(tr("Audio", "音频"), Modifier.weight(1f))
            TimelineIconButton(InkloomIcons.Download, tr("Export audio", "导出音频"), true) { MediaState.request(MediaCommands.EXPORT_AUDIO) }
        }
        page.audioTracks.forEach { clip -> AudioClipRows(clip, app.inkloom.document.AnimationFrames.current(page), lastFrame, onEdit, tr) }
    }
    movies.forEach { image -> MovieRows(page, image, lastFrame, onEdit, tr) }
}

@Composable
private fun AudioClipRows(clip: AudioClip, frame: Int, lastFrame: Float, onEdit: ((InkPage) -> InkPage?) -> Unit, tr: (String, String) -> String) {
    fun change(edit: (AudioClip) -> AudioClip) = onEdit { MediaTracks.update(it, clip.id, edit) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(clip.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        TimelineIconButton(if (clip.muted) InkloomIcons.EyeOff else InkloomIcons.Eye, tr(if (clip.muted) "Unmute" else "Mute", if (clip.muted) "取消静音" else "静音"), true) {
            // Mute is the audio layer's, as its header and the Layer palette show it.
            onEdit { app.inkloom.document.MediaClipEdits.setTrackMuted(it, clip.track, !clip.muted) }
        }
        TimelineIconButton(InkloomIcons.Trash, tr("Delete", "删除"), true) { onEdit { page -> page.copy(audioTracks = page.audioTracks.filterNot { it.id == clip.id }) } }
    }
    DraftBar(tr("Start", "开始"), clip.startFrame + 1f, 1f..lastFrame.coerceAtLeast(clip.startFrame + 1f), { "${it.roundToInt()}" }, 1f) { v ->
        change { MediaTracks.moved(it, v.roundToInt() - 1) }
    }
    // A sound shorter than the shortest clip has no In or Length to choose.
    if (MediaTracks.lastIn(clip.sourceMs) > 0L) DraftBar(tr("In", "入点"), clip.inMs.toFloat(), 0f..MediaTracks.lastIn(clip.sourceMs).toFloat(), ::seconds, 10f) { v ->
        change { MediaTracks.trimmedIn(it, v.roundToLong()) }
    }
    if (MediaTracks.lengthAdjustable(clip.sourceMs - clip.inMs)) DraftBar(tr("Length", "长度"), clip.lengthMs.toFloat(),
        MediaTracks.MIN_LENGTH_MS.toFloat()..(clip.sourceMs - clip.inMs).toFloat(), ::seconds, 10f) { v -> change { MediaTracks.withLength(it, v.roundToLong()) } }
    // The layer's Volume at this frame: with volume keyframes a change keys the frame, as in Audio settings.
    DraftBar(tr("Volume", "音量"), app.inkloom.document.AudioVolumeKeys.volumeAt(clip, frame.toDouble()), 0f..1f, { "${(it * 100).roundToInt()}%" }, .01f) { v ->
        onEdit { app.inkloom.document.AudioVolumeKeys.set(it, clip.track, frame, v) }
    }
}

@Composable
private fun MovieRows(page: InkPage, image: PageElement.Image, lastFrame: Float, onEdit: ((InkPage) -> InkPage?) -> Unit, tr: (String, String) -> String) {
    val movie = image.movie ?: return
    fun change(edit: (MovieSource) -> MovieSource) = onEdit { MediaTracks.updateMovie(it, image.id, edit) }
    StudioSection(page.layers.firstOrNull { it.id == image.layerId }?.name ?: tr("Movie", "影片"))
    DraftBar(tr("Start", "开始"), movie.startFrame + 1f, 1f..lastFrame.coerceAtLeast(movie.startFrame + 1f), { "${it.roundToInt()}" }, 1f) { v ->
        change { it.copy(startFrame = (v.roundToInt() - 1).coerceAtLeast(0)) }
    }
    if (MediaTracks.lastIn(movie.sourceMs) > 0L) DraftBar(tr("In", "入点"), movie.inMs.toFloat(), 0f..MediaTracks.lastIn(movie.sourceMs).toFloat(), ::seconds, 10f) { v ->
        change { MediaTracks.trimmedIn(it, v.roundToLong()) }
    }
    if (MediaTracks.lengthAdjustable(movie.sourceMs - movie.inMs)) DraftBar(tr("Length", "长度"), movie.lengthMs.toFloat(),
        MediaTracks.MIN_LENGTH_MS.toFloat()..(movie.sourceMs - movie.inMs).toFloat(), ::seconds, 10f) { v -> change { MediaTracks.withLength(it, v.roundToLong()) } }
}
