package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.AnimationClock
import app.inkloom.document.AnimationFrames
import app.inkloom.document.AudioClip
import app.inkloom.document.AudioPeaks
import app.inkloom.document.AudioVolumeKeys
import app.inkloom.document.InkPage
import app.inkloom.document.MediaClipEdits
import app.inkloom.document.MediaTracks
import app.inkloom.document.PageElement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** CSP's audio layers and movie layers as tracks of the Timeline palette's frame grid. */
internal object MediaTimeline {
    fun has(page: InkPage): Boolean = page.audioTracks.isNotEmpty() || MediaTracks.movies(page).isNotEmpty()
    fun rate(page: InkPage): Int = AnimationClock.frameRate(page, AnimationClock.WHOLE_PAGE)
    fun extent(page: InkPage): Int = MediaTracks.extent(page, rate(page))

    /** The movie layers in layer order, each with its movie clips. */
    fun movieTracks(page: InkPage): List<Pair<String, List<PageElement.Image>>> {
        val byLayer = MediaTracks.movies(page).groupBy { it.layerId }
        return page.layers.asReversed().mapNotNull { layer -> byLayer[layer.id]?.let { layer.id to it } }
    }
}

/** The track names beside the grid: each audio layer with its mute and a menu (Volume, Rename, Delete); each movie layer. */
@Composable
internal fun MediaTrackHeaders(page: InkPage, trackHeight: Dp, onEdit: TimelineEdit, tr: (String, String) -> String) {
    val frame = AnimationFrames.current(page)
    MediaClipEdits.audioTracks(page).forEach { clips -> AudioTrackHeader(clips.first(), AudioVolumeKeys.volumeAt(clips.first(), frame.toDouble()), trackHeight, onEdit, tr) }
    MediaTimeline.movieTracks(page).forEach { (layerId, _) ->
        Box(Modifier.height(trackHeight).fillMaxWidth().padding(end = 4.dp), contentAlignment = Alignment.CenterStart) {
            Text(page.layers.firstOrNull { it.id == layerId }?.name.orEmpty(), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun AudioTrackHeader(clip: AudioClip, volumeNow: Float, trackHeight: Dp, onEdit: TimelineEdit, tr: (String, String) -> String) {
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    Row(Modifier.height(trackHeight).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Text(clip.name, Modifier.fillMaxWidth().clickable { menu = true }, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(10.dp)) {
                var volume by remember(volumeNow) { mutableFloatStateOf(volumeNow) }
                PropertyBar(tr("Volume", "音量"), volume, 0f..1f, onValue = { volume = it },
                    onFinished = { if (volume != volumeNow) onEdit { AudioVolumeKeys.set(it, clip.track, AnimationFrames.current(it), volume) } },
                    format = { "${(it * 100).roundToInt()}%" }, step = .01f, modifier = Modifier.width(220.dp).padding(horizontal = 12.dp))
                StudioMenuItem(text = { Text(tr("Rename…", "重命名…")) }, onClick = { menu = false; renaming = true })
                StudioMenuItem(text = { Text(tr("Delete", "删除")) }, onClick = { menu = false; onEdit { MediaClipEdits.deleteTrack(it, clip.track) } })
            }
        }
        TimelineIconButton(if (clip.muted) InkloomIcons.EyeOff else InkloomIcons.Eye, tr(if (clip.muted) "Unmute" else "Mute", if (clip.muted) "取消静音" else "静音"), true) {
            onEdit { MediaClipEdits.setTrackMuted(it, clip.track, !clip.muted) }
        }
    }
    if (renaming) AudioTrackRenameDialog(clip.name, tr, { renaming = false }) { name -> renaming = false; onEdit { MediaClipEdits.renameTrack(it, clip.track, name) } }
}

/** The clips of every audio and movie layer on the frame grid, [frameWidth] to a frame, [count] frames. */
@Composable
internal fun MediaClipTracks(page: InkPage, count: Int, frame: Int, frameWidth: Dp, trackHeight: Dp, onEdit: TimelineEdit,
                             tr: (String, String) -> String, onFrame: (Int) -> Unit) {
    val rate = MediaTimeline.rate(page)
    MediaClipEdits.audioTracks(page).forEach { clips ->
        TrackRow(count, frame, frameWidth, trackHeight, clips.first().name, onFrame, keys = clips.first().volumeKeys.map { it.frame }) {
            clips.forEach { clip ->
                val peaks = rememberPeaks(clip)
                ClipBlock(clip.startFrame, MediaClipEdits.frames(clip.lengthMs, rate), clip.name, frameWidth, clip.muted, frame, tr,
                    waveform = peaks?.let { p -> Waveform(p, clip.inMs, clip.lengthMs) },
                    onMove = { to -> onEdit { MediaClipEdits.moveAudio(it, clip.id, to) } },
                    onTrimStart = { d -> onEdit { MediaClipEdits.trimAudioStart(it, clip.id, d, rate) } },
                    onTrimEnd = { d -> onEdit { MediaClipEdits.trimAudioEnd(it, clip.id, d, rate) } },
                    canSplit = MediaClipEdits.splitAudio(page, clip.id, frame, rate) != null, onSplit = { onEdit { MediaClipEdits.splitAudio(it, clip.id, frame, rate) } },
                    canMerge = MediaClipEdits.audioMergeable(page, clip, rate) != null, onMerge = { onEdit { MediaClipEdits.mergeAudio(it, clip.id, rate) } },
                    onDelete = { onEdit { MediaClipEdits.deleteAudio(it, clip.id) } }, onFrame = onFrame)
            }
        }
    }
    MediaTimeline.movieTracks(page).forEach { (layerId, images) ->
        TrackRow(count, frame, frameWidth, trackHeight, page.layers.firstOrNull { it.id == layerId }?.name.orEmpty(), onFrame) {
            images.forEach { image ->
                val m = image.movie!!
                ClipBlock(m.startFrame, MediaClipEdits.frames(m.lengthMs, rate), page.layers.firstOrNull { it.id == layerId }?.name.orEmpty(), frameWidth, false, frame, tr,
                    waveform = null,
                    onMove = { to -> onEdit { MediaClipEdits.moveMovie(it, image.id, to) } },
                    onTrimStart = { d -> onEdit { MediaClipEdits.trimMovieStart(it, image.id, d, rate) } },
                    onTrimEnd = { d -> onEdit { MediaClipEdits.trimMovieEnd(it, image.id, d, rate) } },
                    canSplit = MediaClipEdits.splitMovie(page, image.id, frame, rate) != null, onSplit = { onEdit { MediaClipEdits.splitMovie(it, image.id, frame, rate) } },
                    canMerge = MediaClipEdits.movieMergeable(page, image, rate) != null, onMerge = { onEdit { MediaClipEdits.mergeMovie(it, image.id, rate) } },
                    onDelete = { onEdit { MediaClipEdits.deleteMovie(it, image.id) } }, onFrame = onFrame)
            }
        }
    }
}

/** A sound's peaks, decoded off the main thread the first time it is shown. */
@Composable
private fun rememberPeaks(clip: AudioClip): FloatArray? = produceState(AudioPeaks.cached(clip.assetPath), clip.assetPath) {
    if (value == null) value = withContext(Dispatchers.IO) { runCatching { AudioPeaks.of(clip.assetPath, clip.sourceMs) }.getOrNull() }
}.value

/** The part of a sound's peaks a clip plays. */
private class Waveform(val peaks: FloatArray, val inMs: Long, val lengthMs: Long)

@Composable
private fun TrackRow(count: Int, frame: Int, frameWidth: Dp, trackHeight: Dp, name: String, onFrame: (Int) -> Unit, keys: List<Int> = emptyList(),
                     content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val framePx = with(LocalDensity.current) { frameWidth.toPx() }
    Box(Modifier.width(frameWidth * count).height(trackHeight)
        .drawBehind {
            val w = size.width / count
            drawRect(colors.primary.copy(alpha = .22f), Offset(w * frame, 0f), Size(w, size.height))
            for (f in 1 until count) drawLine(colors.onSurface.copy(alpha = .10f), Offset(w * f, 0f), Offset(w * f, size.height), 1f)
        }
        .semantics { contentDescription = name }
        .pointerInput(count) { detectTapGestures(onTap = { onFrame((it.x / framePx).toInt().coerceIn(0, count - 1)) }) }) {
        content()
        // The layer's volume keyframes, drawn over its clips.
        if (keys.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
            val w = size.width / count
            val r = minOf(w, size.height) * .3f
            keys.filter { it in 0 until count }.forEach { f ->
                val cx = w * f + w / 2f; val cy = size.height / 2f
                drawPath(Path().apply { moveTo(cx, cy - r); lineTo(cx + r, cy); lineTo(cx, cy + r); lineTo(cx - r, cy); close() }, colors.onSurface)
            }
        }
    }
}

/**
 * One clip: a drag moves it, a drag on either end trims that end (the other stays), a tap shows the
 * frame under it and a long press opens Split at the current frame, Merge with the next clip and Delete.
 */
@Composable
private fun ClipBlock(start: Int, frames: Int, name: String, frameWidth: Dp, muted: Boolean, frame: Int, tr: (String, String) -> String,
                      waveform: Waveform?, onMove: (Int) -> Unit, onTrimStart: (Int) -> Unit, onTrimEnd: (Int) -> Unit,
                      canSplit: Boolean, onSplit: () -> Unit, canMerge: Boolean, onMerge: () -> Unit, onDelete: () -> Unit, onFrame: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val framePx = with(density) { frameWidth.toPx() }
    var shift by remember(start, frames) { mutableFloatStateOf(0f) }
    var head by remember(start, frames) { mutableFloatStateOf(0f) }
    var tail by remember(start, frames) { mutableFloatStateOf(0f) }
    var menu by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(6.dp)
    val ink = colors.onSurface.copy(alpha = if (muted) .25f else .55f)
    fun dp(px: Float) = with(density) { px.toDp() }
    fun Modifier.drag(onDelta: (Float) -> Unit, onEnd: (Int) -> Unit) = pointerInput(start, frames) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var total = 0f
            val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); total += over; onDelta(total) } ?: return@awaitEachGesture
            horizontalDrag(slop.id) { change -> total += change.positionChange().x; onDelta(total); change.consume() }
            onDelta(0f)
            (total / framePx).roundToInt().takeIf { it != 0 }?.let(onEnd)
        }
    }
    Box(Modifier.offset(x = frameWidth * start + dp(shift + head)).padding(vertical = 3.dp)
        .width((frameWidth * frames + dp(tail - head)).coerceAtLeast(frameWidth)).fillMaxHeight().clip(shape)
        .background(colors.surfaceContainerHighest, shape).border(1.dp, colors.outline, shape)
        .drawBehind {
            val wave = waveform ?: return@drawBehind
            val mid = size.height / 2f
            val step = 2f
            var x = 0f
            while (x < size.width) {
                val bucket = ((wave.inMs + x / size.width * wave.lengthMs) / AudioPeaks.BUCKET_MS).toInt()
                val v = wave.peaks.getOrElse(bucket) { 0f } * mid * .9f
                drawLine(ink, Offset(x, mid - v), Offset(x, mid + v), 1.2f)
                x += step
            }
        }
        .semantics { contentDescription = name }
        .pointerInput(start, frames) {
            detectTapGestures(onTap = { onFrame(start + (it.x / framePx).toInt()) }, onLongPress = { menu = true })
        }
        .drag({ shift = it }) { d -> onMove((start + d).coerceAtLeast(0)) }) {
        Text(name, Modifier.align(Alignment.TopStart).padding(horizontal = 10.dp), fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Clip)
        Box(Modifier.align(Alignment.CenterStart).width(8.dp).fillMaxHeight().background(colors.outline.copy(alpha = .35f), shape).drag({ head = it }, onTrimStart))
        Box(Modifier.align(Alignment.CenterEnd).width(8.dp).fillMaxHeight().background(colors.outline.copy(alpha = .35f), shape).drag({ tail = it }, onTrimEnd))
        DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(10.dp)) {
            if (canSplit) StudioMenuItem(text = { Text(tr("Split clip", "分割剪辑")) }, onClick = { menu = false; onSplit() })
            if (canMerge) StudioMenuItem(text = { Text(tr("Merge clips", "合并剪辑")) }, onClick = { menu = false; onMerge() })
            StudioMenuItem(text = { Text(tr("Delete", "删除")) }, onClick = { menu = false; onDelete() })
        }
    }
}

@Composable
private fun AudioTrackRenameDialog(initial: String, tr: (String, String) -> String, onDismiss: () -> Unit, onRename: (String) -> Unit) {
    var value by remember { mutableStateOf(initial) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Rename", "重命名")) },
        text = { StudioOutlinedTextField(value, { value = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { androidx.compose.material3.Button(onClick = { onRename(value) }, enabled = value.isNotBlank()) { Text(tr("Rename", "重命名")) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
    )
}
