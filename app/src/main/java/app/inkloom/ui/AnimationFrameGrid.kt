package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.AnimationCelNames
import app.inkloom.document.AnimationClock
import app.inkloom.document.AnimationEdits
import app.inkloom.document.AnimationFrames
import app.inkloom.document.AnimationLightTable
import app.inkloom.document.AnimationNames
import app.inkloom.document.AnimationTrack
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import kotlin.math.roundToInt

private val FrameWidth = 24.dp
private val TrackHeight = 30.dp
private val NameWidth = 72.dp
private const val ExtraFrames = 12

/** A copied block: the drawing and how long it shows, in its own track. */
private data class CopiedBlock(val folderId: String, val layerId: String, val frames: Int)

/**
 * CSP's Timeline palette tracks: a row of frames per animation folder, cels as blocks. Tap a frame
 * to show it; drag a block to move it (with Alt, a copy), drag its end to hold it longer or
 * shorter; long press a frame for Assign cel to frame, New animation cel, Copy, Cut, Paste,
 * Delete and the rest. The frame numbers carry the start and end handles of the played range.
 */
@Composable
internal fun AnimationFrameGrid(page: InkPage, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit,
                                onSelectCel: (String) -> Unit, onAssignMultiple: (folderId: String, frame: Int) -> Unit) {
    val tracks = AnimationClock.folders(page)
    if (tracks.isEmpty() && !MediaTimeline.has(page)) return
    // CSP's Enable timeline off: the tracks cannot be edited.
    @Suppress("NAME_SHADOWING") val onEdit: TimelineEdit = if (page.transport.timelineEnabled) onEdit else { _ -> }
    val count = (maxOf(AnimationFrames.lastFrame(page), AnimationFrames.end(page), MediaTimeline.extent(page)) + 1 + ExtraFrames).coerceAtMost(AnimationClock.MAX_FRAMES)
    val scroll = rememberScrollState()
    var copied by remember { mutableStateOf<CopiedBlock?>(null) }
    // CSP's Thumbnail size and Display transparent area (Timeline palette menu).
    val look = LocalCanvasPreferences.current.animation
    val thumbnail = look.timelineThumbnails
    val trackHeight = if (thumbnail == app.inkloom.settings.TimelineThumbnailSize.NONE) TrackHeight else maxOf(TrackHeight, thumbnail.height + 18.dp)
    fun show(at: Int, folder: InkLayer?) {
        var shown: String? = null
        onEdit { current -> AnimationFrames.goTo(current, at).also { next ->
            shown = folder?.let { f -> next.layers.firstOrNull { it.id == f.id }?.animation?.current } } }
        shown?.let(onSelectCel)
    }
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.width(NameWidth)) {
            Box(Modifier.height(20.dp))
            tracks.forEach { folder ->
                Column(Modifier.height(trackHeight).fillMaxWidth().padding(end = 4.dp), verticalArrangement = Arrangement.Center) {
                    Text(folder.name, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    // CSP's thumbnail list: every cel of the folder; a tap picks the cel and the frame it is set at.
                    if (thumbnail != app.inkloom.settings.TimelineThumbnailSize.NONE) CelThumbnailList(page, folder, thumbnail.height, look.timelineTransparent) { cel ->
                        val at = folder.animation?.let { a -> AnimationTrack.blocks(a).firstOrNull { it.cel.layerId == cel }?.start }
                        if (at != null) show(at, folder)
                        onSelectCel(cel)
                    }
                }
            }
            MediaTrackHeaders(page, TrackHeight, onEdit, tr)
        }
        Column(Modifier.weight(1f).horizontalScroll(scroll)) {
            FrameRuler(page, count, frame, tr, onEdit) { show(it, null) }
            tracks.forEach { folder ->
                FrameTrack(page, folder, count, frame, tr, onEdit, copied, { copied = it }, { show(it, folder) },
                    { onAssignMultiple(folder.id, it) }, onSelectCel, trackHeight, thumbnail, look.timelineTransparent)
            }
            MediaClipTracks(page, count, frame, FrameWidth, TrackHeight, onEdit, tr) { show(it, null) }
        }
    }
}

/** Frame numbers from 1, the current frame, and the start and end handles to drag. */
@Composable
private fun FrameRuler(page: InkPage, count: Int, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit, onFrame: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val framePx = with(LocalDensity.current) { FrameWidth.toPx() }
    val start = AnimationFrames.start(page)
    val end = AnimationFrames.end(page)
    val tapped by rememberUpdatedState(onFrame)
    val project = page.animationProject
    val rate = app.inkloom.document.AnimationClock.frameRate(page, app.inkloom.document.AnimationClock.WHOLE_PAGE)
    var labelAt by remember { mutableStateOf<Int?>(null) }
    var creating by remember { mutableStateOf<Int?>(null) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // CSP's timeline labels sit above the frame numbers.
    if (page.timelineLabels.isNotEmpty()) Box(Modifier.width(FrameWidth * count).height(14.dp)) {
        page.timelineLabels.forEach { label ->
            Text(label.text, Modifier.offset(x = FrameWidth * label.frame).padding(start = 2.dp), fontSize = 9.sp, color = colors.primary, maxLines = 1)
        }
    }
    Box(Modifier.width(FrameWidth * count).height(20.dp)
        .frameBackground(count, frame, start, end, colors.primary, colors.onSurface)
        .pointerInput(count) { detectTapGestures(onTap = { tapped((it.x / framePx).toInt().coerceIn(0, count - 1)) },
            onLongPress = { labelAt = (it.x / framePx).toInt().coerceIn(0, count - 1) }) }) {
        Row {
            repeat(count) { f ->
                Box(Modifier.width(FrameWidth).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    // Frames, or seconds + frames / timecode at each second, counted from the start frame.
                    val shown = if (project.playbackTime == app.inkloom.document.PlaybackTimeDisplay.FRAMES || f % rate == 0) project.frameLabel(f, rate) else ""
                    Text(shown, fontSize = 9.sp, color = colors.onSurfaceVariant, maxLines = 1, softWrap = false)
                }
            }
        }
        labelAt?.let { at ->
            Box(Modifier.offset(x = FrameWidth * at)) {
                DropdownMenu(true, { labelAt = null }, shape = RoundedCornerShape(10.dp)) {
                    StudioMenuItem(text = { Text(tr("Create timeline label…", "创建时间轴标签…")) }, onClick = { labelAt = null; creating = at })
                    if (page.timelineLabels.any { it.frame == at }) StudioMenuItem(text = { Text(tr("Delete timeline label", "删除时间轴标签")) },
                        onClick = { labelAt = null; onEdit { app.inkloom.document.AnimationLabels.deleteTimelineLabel(it, at) } })
                }
            }
        }
        creating?.let { at ->
            AnimationLabelDialog(tr("Create timeline label", "创建时间轴标签"), ranged = false, tr, { creating = null }) { text, _ ->
                createTimelineLabel(onEdit, at, text) {
                    android.widget.Toast.makeText(context, tr("A timeline label with this text exists", "已有同名时间轴标签"), android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        }
        RangeHandle(start, tr("Start frame", "开始帧"), framePx, count, atEnd = false) { at -> onEdit { AnimationFrames.setStart(it, at) } }
        RangeHandle(end, tr("End frame", "结束帧"), framePx, count, atEnd = true) { at -> onEdit { AnimationFrames.setEnd(it, at) } }
    }
}

/** CSP's blue start or end frame square, dragged along the frame numbers. */
@Composable
private fun RangeHandle(at: Int, label: String, framePx: Float, count: Int, atEnd: Boolean, onMoved: (Int) -> Unit) {
    var drag by remember { mutableFloatStateOf(0f) }
    val moved by rememberUpdatedState(onMoved)
    val current by rememberUpdatedState(at)
    val handle = 8.dp
    val x = FrameWidth * at + (if (atEnd) FrameWidth - handle else 0.dp)
    Box(Modifier.offset(x = x + with(LocalDensity.current) { drag.toDp() }).size(handle, 20.dp)
        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
        .semantics { contentDescription = label }
        .pointerInput(count) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); drag += over } ?: return@awaitEachGesture
                horizontalDrag(slop.id) { change: PointerInputChange -> drag += change.positionChange().x; change.consume() }
                val target = (current + (drag / framePx).roundToInt()).coerceIn(0, count - 1)
                drag = 0f
                if (target != current) moved(target)
            }
        })
}

/** One track: its frames, the current frame, its cel blocks and the long-press menu. */
@Composable
private fun FrameTrack(page: InkPage, folder: InkLayer, count: Int, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit,
                       copied: CopiedBlock?, onCopy: (CopiedBlock?) -> Unit, onFrame: (Int) -> Unit, onAssignMultiple: (Int) -> Unit,
                       onSelectCel: (String) -> Unit, trackHeight: androidx.compose.ui.unit.Dp,
                       thumbnail: app.inkloom.settings.TimelineThumbnailSize, transparent: Boolean) {
    val animation = requireNotNull(folder.animation)
    val colors = MaterialTheme.colorScheme
    val framePx = with(LocalDensity.current) { FrameWidth.toPx() }
    var menuFrame by remember { mutableStateOf<Int?>(null) }
    val tapped by rememberUpdatedState(onFrame)
    Box(Modifier.width(FrameWidth * count).height(trackHeight)
        .frameBackground(count, frame, AnimationFrames.start(page), AnimationFrames.end(page), colors.primary, colors.onSurface)
        .semantics { contentDescription = folder.name }
        .pointerInput(count) {
            detectTapGestures(onTap = { tapped((it.x / framePx).toInt().coerceIn(0, count - 1)) },
                onLongPress = { menuFrame = (it.x / framePx).toInt().coerceIn(0, count - 1) })
        }) {
        AnimationTrack.blocks(animation).forEach { block ->
            // A cel pasted from another track shows its name until Create all corresponding cels makes its layer.
            val name = page.layers.firstOrNull { it.id == block.cel.layerId }?.name ?: app.inkloom.document.AnimationClips.pendingName(block.cel.layerId) ?: return@forEach
            CelBlock(page, folder.id, block, name, framePx, onEdit, onFrame, thumbnail, transparent) { menuFrame = it }
        }
        ClipHandles(folder.id, animation, FrameWidth, colors.primary.copy(alpha = .45f), onEdit)
        // CSP's track labels, at the top of the track over the frames they cover.
        animation.labels.forEach { label ->
            Text(label.shown, Modifier.offset(x = FrameWidth * label.frame).width(FrameWidth * label.length).padding(start = 2.dp)
                .background(colors.tertiaryContainer.copy(alpha = .8f), RoundedCornerShape(4.dp)), fontSize = 8.sp, maxLines = 1)
        }
        val at = menuFrame
        Box(Modifier.offset(x = FrameWidth * (at ?: 0))) {
            if (at != null) FrameMenu(page, folder, at, tr, onEdit, copied, onCopy, onAssignMultiple, onSelectCel) { menuFrame = null }
        }
    }
}

/** An assigned cel: tap selects the frame under it, drag moves it (Alt: copies), its end handle holds it longer or shorter. */
@Composable
private fun CelBlock(page: InkPage, folderId: String, block: AnimationTrack.Block, name: String, framePx: Float, onEdit: TimelineEdit,
                     onFrame: (Int) -> Unit, thumbnail: app.inkloom.settings.TimelineThumbnailSize, transparent: Boolean, onMenu: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var shift by remember(block) { mutableFloatStateOf(0f) }
    var stretch by remember(block) { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val shape = RoundedCornerShape(6.dp)
    val width = (FrameWidth * block.cel.frames + with(density) { stretch.toDp() }).coerceAtLeast(FrameWidth)
    Box(Modifier.offset(x = FrameWidth * block.start + with(density) { shift.toDp() }).padding(vertical = 3.dp)
        .width(width).fillMaxHeight().clip(shape)
        .background(colors.surfaceContainerHighest, shape).border(1.dp, colors.outline, shape)
        .semantics { contentDescription = name }
        .pointerInput(block) {
            detectTapGestures(onTap = { onFrame(block.start + (it.x / framePx).toInt()) },
                onLongPress = { onMenu(block.start + (it.x / framePx).toInt()) })
        }
        .pointerInput(block) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val copy = currentEvent.keyboardModifiers.isAltPressed
                val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); shift += over } ?: return@awaitEachGesture
                horizontalDrag(slop.id) { change -> shift += change.positionChange().x; change.consume() }
                val target = (block.start + (shift / framePx).roundToInt()).coerceAtLeast(0)
                shift = 0f
                if (target != block.start) onEdit { AnimationTrack.move(it, folderId, block.index, target, copy, ActiveCanvasPreferences.value.animation.linkTrackLabels) }
            }
        }) {
        // CSP's clip thumbnail: the cel's picture at the start of its clip, sized as the thumbnail list.
        if (thumbnail != app.inkloom.settings.TimelineThumbnailSize.NONE) Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 3.dp)) {
            CelThumbnail(page, block.cel.layerId, thumbnail.height, transparent)
            Text(name, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Clip)
        } else Text(name, Modifier.align(Alignment.CenterStart).padding(horizontal = 4.dp), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Clip)
        // CSP's clip end: dragged to hold the cel longer or shorter.
        Box(Modifier.align(Alignment.CenterEnd).width(8.dp).fillMaxHeight().background(colors.outline.copy(alpha = .35f), shape)
            .pointerInput(block) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); stretch += over } ?: return@awaitEachGesture
                    horizontalDrag(slop.id) { change -> stretch += change.positionChange().x; change.consume() }
                    val frames = (block.cel.frames + (stretch / framePx).roundToInt()).coerceAtLeast(1)
                    stretch = 0f
                    if (frames != block.cel.frames) onEdit { AnimationTrack.stretch(it, folderId, block.index, frames) }
                }
            })
    }
}

/** CSP's Timeline pop-up menu on one frame of one track. */
@Composable
private fun FrameMenu(page: InkPage, folder: InkLayer, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit,
                      copied: CopiedBlock?, onCopy: (CopiedBlock?) -> Unit, onAssignMultiple: (Int) -> Unit, onSelectCel: (String) -> Unit,
                      onClose: () -> Unit) {
    val animation = requireNotNull(folder.animation)
    val entry = AnimationFrames.entryAt(animation, frame)?.takeUnless { animation.cels[it].isEmpty }
    val block = entry?.let { index -> AnimationTrack.blocks(animation).firstOrNull { it.index == index } }
    var picking by remember { mutableStateOf(false) }
    var trackLabel by remember { mutableStateOf<Int?>(null) }
    trackLabel?.let { at ->
        AnimationLabelDialog(tr("Create track label", "创建轨道标签"), ranged = true, tr, { trackLabel = null; onClose() }) { text, length ->
            onEdit { app.inkloom.document.AnimationLabels.createTrackLabel(it, folder.id, at, text, length) }
        }
        return
    }
    val cels = page.layers.filter { it.parentId == folder.id }.asReversed()
    DropdownMenu(true, onClose, shape = RoundedCornerShape(10.dp)) {
        @Composable fun item(en: String, zh: String, run: () -> Unit) = StudioMenuItem(text = { Text(tr(en, zh)) }, onClick = { onClose(); run() })
        if (picking) {
            cels.forEach { cel -> StudioMenuItem(text = { Text(cel.name) }, onClick = { onClose(); onEdit { AnimationTrack.assign(it, folder.id, frame, cel.id) } }) }
            return@DropdownMenu
        }
        if (cels.isNotEmpty()) StudioMenuItem(text = { Text(tr("Assign cel to frame", "指定赛璐到帧")) }, onClick = { picking = true })
        item("Assign multiple cels…", "指定多个赛璐…") { onAssignMultiple(frame) }
        item("New animation cel", "新建动画赛璐") {
            var made: String? = null
            onEdit { current -> AnimationEdits.addCel(AnimationFrames.goTo(current, frame), folder.id, AnimationNames())?.also { made = it.second }?.first }
            made?.let(onSelectCel)
        }
        if (block != null) {
            item("Cut", "剪切") {
                onCopy(CopiedBlock(folder.id, block.cel.layerId, block.cel.frames))
                onEdit { AnimationTrack.remove(it, folder.id, block.index) }
            }
            item("Copy", "复制") { onCopy(CopiedBlock(folder.id, block.cel.layerId, block.cel.frames)) }
        }
        // A clip pasted on another track keeps its cel by name (CSP's Duplicating a clip).
        if (copied != null) item("Paste", "粘贴") {
            onEdit { AnimationTrack.paste(it, folder.id, frame, app.inkloom.document.AnimationClips.pastedCel(it, folder.id, copied.layerId), copied.frames) }
        }
        if (block != null) {
            item("Delete", "删除") { onEdit { AnimationTrack.remove(it, folder.id, block.index) } }
            val pinned = animation.lightTable.generalLayers.any { it.layerId == block.cel.layerId }
            item(if (pinned) "Unpin from light table" else "Pin to light table", if (pinned) "从透写台取消固定" else "固定到透写台") {
                onEdit { AnimationLightTable.toggle(it, folder.id, block.cel.layerId) }
            }
        }
        // The menu stays until the label dialog closes, so it is not closed first.
        StudioMenuItem(text = { Text(tr("Create track label…", "创建轨道标签…")) }, onClick = { trackLabel = frame })
        item("Inbetween ○", "中割 ○") { onEdit { app.inkloom.document.AnimationLabels.createInbetween(it, folder.id, frame, app.inkloom.document.TrackLabelKind.INBETWEEN_OPEN) } }
        item("Inbetween ●", "中割 ●") { onEdit { app.inkloom.document.AnimationLabels.createInbetween(it, folder.id, frame, app.inkloom.document.TrackLabelKind.INBETWEEN_FILLED) } }
        if (animation.labels.any { frame in it.frame until it.frame + it.length }) item("Delete track label", "删除轨道标签") {
            onEdit { app.inkloom.document.AnimationLabels.deleteTrackLabel(it, folder.id, frame) }
        }
        AnimationClipMenuItems(folder, frame, tr, onEdit, onClose)
        item("Rename in timeline order", "按时间轴顺序重命名") { onEdit { AnimationCelNames.renameInTimelineOrder(it, folder.id) } }
        item("Rename in layer order", "按图层顺序重命名") { onEdit { AnimationCelNames.renameInLayerOrder(it, folder.id) } }
    }
}

/** Frame lines, the frames outside the played range dimmed, and the current frame marked. */
private fun Modifier.frameBackground(count: Int, frame: Int, start: Int, end: Int, accent: Color, ink: Color): Modifier = drawBehind {
    val w = size.width / count
    drawRect(ink.copy(alpha = .06f), Offset.Zero, Size(w * start, size.height))
    drawRect(ink.copy(alpha = .06f), Offset(w * (end + 1), 0f), Size((size.width - w * (end + 1)).coerceAtLeast(0f), size.height))
    drawRect(accent.copy(alpha = .22f), Offset(w * frame, 0f), Size(w, size.height))
    for (f in 1 until count) drawLine(ink.copy(alpha = .10f), Offset(w * f, 0f), Offset(w * f, size.height), 1f)
}
