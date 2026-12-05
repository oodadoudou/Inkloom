package app.inkloom.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationClipMoves
import kotlin.math.roundToInt
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import app.inkloom.document.AnimationClips
import app.inkloom.document.AnimationFolder
import app.inkloom.document.InkLayer

/** CSP's Edit track clip items in the Timeline pop-up menu: Create all corresponding cels, Merge clips, Split clip. */
@Composable
internal fun AnimationClipMenuItems(folder: InkLayer, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit, onClose: () -> Unit) {
    val animation = folder.animation ?: return
    val clips = AnimationClips.clips(animation)
    val clip = clips.firstOrNull { frame in it }
    @Composable fun item(en: String, zh: String, run: () -> Unit) = StudioMenuItem(text = { Text(tr(en, zh)) }, onClick = { onClose(); run() })
    if (clip != null && clips.any { it.first > clip.last }) item("Merge clips", "合并片段") { onEdit { AnimationClips.merge(it, folder.id, frame) } }
    if (clip != null && frame != clip.first) item("Split clip", "分割片段") { onEdit { AnimationClips.split(it, folder.id, frame) } }
    item("Create all corresponding cels", "创建支持的所有赛璐") { onEdit { AnimationClips.createCorrespondingCels(it, folder.id) } }
}

/**
 * Each clip's bar along the foot of its track, as a handle: a drag on the bar moves the whole clip,
 * a drag on either end trims that end ([AnimationClipMoves]).
 */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.ClipHandles(folderId: String, folder: AnimationFolder, frameWidth: androidx.compose.ui.unit.Dp,
                                                                     color: Color, onEdit: TimelineEdit) {
    AnimationClips.clips(folder).forEach { clip -> ClipHandle(folderId, clip, frameWidth, color, onEdit) }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.ClipHandle(folderId: String, clip: IntRange, frameWidth: androidx.compose.ui.unit.Dp,
                                                                   color: Color, onEdit: TimelineEdit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val framePx = with(density) { frameWidth.toPx() }
    var shift by androidx.compose.runtime.remember(clip) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var head by androidx.compose.runtime.remember(clip) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var tail by androidx.compose.runtime.remember(clip) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    fun dp(px: Float) = with(density) { px.toDp() }
    fun Modifier.drag(onDelta: (Float) -> Unit, onEnd: (Int) -> Unit) = pointerInput(clip) {
        awaitEachGesture {
            val down = awaitFirstDown()
            var total = 0f
            val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, over -> change.consume(); total += over; onDelta(total) } ?: return@awaitEachGesture
            horizontalDrag(slop.id) { change -> total += change.positionChange().x; onDelta(total); change.consume() }
            onDelta(0f)
            (total / framePx).roundToInt().takeIf { it != 0 }?.let(onEnd)
        }
    }
    val length = clip.last - clip.first + 1
    val label = tr("Clip", "片段")
    Box(Modifier.align(Alignment.BottomStart).offset(x = frameWidth * clip.first + dp(shift + head))
        .width((frameWidth * length + dp(tail - head)).coerceAtLeast(frameWidth)).height(8.dp)
        .semantics { contentDescription = label }
        .drawBehind {
            val h = 3f * density.density
            drawRoundRect(color, Offset(1f, size.height - h), Size(size.width - 2f, h), CornerRadius(h / 2f))
        }
        .drag({ shift = it }) { by -> onEdit { AnimationClipMoves.move(it, folderId, clip, by) } }) {
        Box(Modifier.align(Alignment.CenterStart).width(8.dp).fillMaxHeight().drag({ head = it }) { by -> onEdit { AnimationClipMoves.trim(it, folderId, clip, by, 0) } })
        Box(Modifier.align(Alignment.CenterEnd).width(8.dp).fillMaxHeight().drag({ tail = it }) { by -> onEdit { AnimationClipMoves.trim(it, folderId, clip, 0, by) } })
    }
}
