package app.inkloom.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationFrames
import app.inkloom.document.AudioClip
import app.inkloom.document.AudioVolumeKeys
import app.inkloom.document.InkPage
import app.inkloom.document.MediaClipEdits
import app.inkloom.document.MediaTracks
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.Sage
import kotlin.math.roundToInt

/** The audio layer the Layer palette has selected (its track key), whose Audio settings show under it. */
internal object AudioLayerSelection {
    var track by androidx.compose.runtime.mutableStateOf<String?>(null)
}

/**
 * CSP's audio layers in the Layer palette, above the drawing layers: the eye mutes, a tap selects the
 * layer and shows its Audio settings (Start time, Volume), a long press renames or deletes it. They
 * are rows of the palette only; the sound stays a page audio track, so no layer role is added.
 */
internal fun LazyListScope.audioLayerRows(page: InkPage, rowHeight: Dp) {
    MediaClipEdits.audioTracks(page).forEach { clips ->
        item(key = "audio:" + clips.first().track) { AudioLayerRow(page, clips.first(), rowHeight) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AudioLayerRow(page: InkPage, clip: AudioClip, rowHeight: Dp) {
    val edit = LocalEditorBridge.current?.commandHost?.animation
    fun change(next: (InkPage) -> InkPage?) { edit?.pageEdit(next) }
    val selected = AudioLayerSelection.track == clip.track
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    val ink = if (selected) Color.White else Ink
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(rowHeight).background(if (selected) Sage else Paper)
            .semantics { contentDescription = clip.name }
            .combinedClickable(onClick = { AudioLayerSelection.track = if (selected) null else clip.track }, onLongClick = { menu = true }),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(4.dp).fillMaxHeight())
            Box(Modifier.width(30.dp).fillMaxHeight().background(Paper).clickable { change { MediaClipEdits.setTrackMuted(it, clip.track, !clip.muted) } },
                contentAlignment = Alignment.Center) {
                Icon(if (clip.muted) InkloomIcons.EyeOff else InkloomIcons.Eye, tr(if (clip.muted) "Unmute" else "Mute", if (clip.muted) "取消静音" else "静音"),
                    Modifier.size(18.dp), tint = MutedInk)
            }
            Icon(InkloomIcons.Timeline, null, Modifier.padding(horizontal = 8.dp).size(18.dp), tint = ink)
            Text(clip.name, Modifier.weight(1f), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(10.dp)) {
                StudioMenuItem(text = { Text(tr("Rename…", "重命名…")) }, onClick = { menu = false; renaming = true })
                StudioMenuItem(text = { Text(tr("Delete", "删除")) }, onClick = { menu = false; change { MediaClipEdits.deleteTrack(it, clip.track) } })
            }
        }
        if (selected) AudioSettings(page, clip, ::change)
    }
    if (renaming) AudioLayerRenameDialog(clip.name, { renaming = false }) { name -> renaming = false; change { MediaClipEdits.renameTrack(it, clip.track, name) } }
}

/**
 * CSP's Audio settings of the selected audio layer: Start time, the frame of the sound playback
 * starts from (0 plays it from the beginning), and Volume.
 */
@Composable
private fun AudioSettings(page: InkPage, clip: AudioClip, change: ((InkPage) -> InkPage?) -> Unit) {
    val rate = MediaTimeline.rate(page)
    val inFrames = (clip.inMs * rate / 1000L).toInt()
    var start by remember(inFrames) { mutableFloatStateOf(inFrames.toFloat()) }
    val frame = AnimationFrames.current(page)
    val volumeNow = AudioVolumeKeys.volumeAt(clip, frame.toDouble())
    var volume by remember(volumeNow) { mutableFloatStateOf(volumeNow) }
    val last = (MediaTracks.lastIn(clip.sourceMs) * rate / 1000L).toFloat()
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        // A sound under a frame long has no later frame to start from.
        if (last >= 1f) PropertyBar(tr("Start time", "开始时间"), start, 0f..last, onValue = { start = it },
            onFinished = { start.roundToInt().takeIf { it != inFrames }?.let { f -> change { MediaTracks.update(it, clip.id) { c -> MediaTracks.trimmedIn(c, f * 1000L / rate) } } } },
            format = { "${it.roundToInt()}" }, step = 1f)
        PropertyBar(tr("Volume", "音量"), volume, 0f..1f, onValue = { volume = it },
            onFinished = { if (volume != volumeNow) change { AudioVolumeKeys.set(it, clip.track, frame, volume) } },
            format = { "${(it * 100).roundToInt()}%" }, step = .01f)
        VolumeKeyRow(page, clip.track, frame, change)
    }
}

/** CSP's previous keyframe, add/delete keyframe and next keyframe for the layer's volume. */
@Composable
private fun VolumeKeyRow(page: InkPage, track: String, frame: Int, change: ((InkPage) -> InkPage?) -> Unit) {
    val previous = AudioVolumeKeys.previous(page, track, frame)
    val next = AudioVolumeKeys.next(page, track, frame)
    val keyed = AudioVolumeKeys.keyAt(page, track, frame) != null
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        TimelineIconButton(InkloomIcons.KeyframePrevious, tr("Previous keyframe", "上一个关键帧"), previous != null) {
            previous?.let { f -> change { AnimationFrames.goTo(it, f) } }
        }
        androidx.compose.material3.IconButton({ change { AudioVolumeKeys.toggle(it, track, frame) } }, Modifier.size(32.dp)) {
            Icon(InkloomIcons.Keyframe, if (keyed) tr("Delete keyframe", "删除关键帧") else tr("Add keyframe", "添加关键帧"), Modifier.size(18.dp),
                tint = if (keyed) Sage else androidx.compose.material3.LocalContentColor.current)
        }
        TimelineIconButton(InkloomIcons.KeyframeNext, tr("Next keyframe", "下一个关键帧"), next != null) {
            next?.let { f -> change { AnimationFrames.goTo(it, f) } }
        }
    }
}

@Composable
private fun AudioLayerRenameDialog(initial: String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Rename", "重命名")) },
        text = { StudioOutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { androidx.compose.material3.Button(onClick = { onRename(value) }, enabled = value.isNotBlank()) { Text(tr("Rename", "重命名")) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}
