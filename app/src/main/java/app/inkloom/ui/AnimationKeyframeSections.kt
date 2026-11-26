package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.CameraFraming
import app.inkloom.document.CameraPose
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.KeyEase
import app.inkloom.document.LayerMotionEdits
import app.inkloom.document.LayerPose
import app.inkloom.document.PageCropTransform

/**
 * CSP's layer keyframes for [targets] (the animation folder and the selected layer): keys at the
 * playhead [frame], and the pose there. Changing a value keys it at the playhead.
 */
@Composable
internal fun LayerKeyframeSection(page: InkPage, targets: List<InkLayer>, frame: Int, tr: (String, String) -> String,
                                  onEdit: TimelineEdit, onFrame: (Int) -> Unit) {
    if (targets.isEmpty()) return
    StudioSection(tr("Keyframes", "关键帧"))
    var chosen by remember(targets.map { it.id }) { mutableIntStateOf(targets.lastIndex) }
    val target = targets[chosen.coerceIn(0, targets.lastIndex)]
    if (targets.size > 1) StudioSegmented(targets.map { it.name }, chosen.coerceIn(0, targets.lastIndex), { chosen = it })
    val motion = target.motion
    val key = motion?.keyAt(frame)
    KeyframeRow(motion?.keys?.map { it.frame }.orEmpty(), frame, key != null, tr, onFrame,
        onAdd = { onEdit { LayerMotionEdits.setPose(it, target.id, frame, motion?.at(frame) ?: LayerPose.IDENTITY) } },
        onRemove = { onEdit { LayerMotionEdits.update(it, target.id) { m -> m.without(frame) } } })
    val pose = motion?.at(frame) ?: LayerPose.IDENTITY
    fun set(next: LayerPose) = onEdit { LayerMotionEdits.setPose(it, target.id, frame, next) }
    val w = PageCropTransform.visibleWidth(page); val h = PageCropTransform.visibleHeight(page)
    StudioSliderRow("X", pose.x, -w..w, { set(pose.copy(x = it)) }, unit = "px", decimals = 0)
    StudioSliderRow("Y", pose.y, -h..h, { set(pose.copy(y = it)) }, unit = "px", decimals = 0)
    StudioSliderRow(tr("Scale", "缩放"), pose.scale * 100f, 1f..400f, { set(pose.copy(scale = it / 100f)) }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Rotation", "旋转"), pose.rotation, -360f..360f, { set(pose.copy(rotation = it)) }, unit = "°", decimals = 0)
    StudioSliderRow(tr("Opacity", "不透明度"), pose.opacity * 100f, 0f..100f, { set(pose.copy(opacity = it / 100f)) }, unit = "%", decimals = 0)
    if (key != null) EaseRow(key.ease, tr) { ease -> onEdit { LayerMotionEdits.update(it, target.id) { m -> m.with(key.copy(ease = ease)) } } }
}

/** CSP's 2D camera: on or off, its keys, and where it looks at the playhead [frame]. */
@Composable
internal fun CameraKeyframeSection(page: InkPage, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit, onFrame: (Int) -> Unit) {
    val track = page.camera
    StudioCheckRow(tr("Camera", "摄像机"), track != null, { on ->
        onEdit { current -> if (on) CameraFraming.setPose(current, frame, CameraPose.IDENTITY) else current.copy(camera = null) }
    })
    if (track == null) return
    val key = track.keyAt(frame)
    KeyframeRow(track.keys.map { it.frame }, frame, key != null, tr, onFrame,
        onAdd = { onEdit { CameraFraming.setPose(it, frame, track.at(frame)) } },
        onRemove = { onEdit { CameraFraming.update(it) { t -> t.without(frame) } } })
    val pose = track.at(frame)
    fun set(next: CameraPose) = onEdit { CameraFraming.setPose(it, frame, next) }
    val w = PageCropTransform.visibleWidth(page); val h = PageCropTransform.visibleHeight(page)
    StudioSliderRow("X", pose.centerX * w, 0f..w, { set(pose.copy(centerX = it / w.coerceAtLeast(1f))) }, unit = "px", decimals = 0)
    StudioSliderRow("Y", pose.centerY * h, 0f..h, { set(pose.copy(centerY = it / h.coerceAtLeast(1f))) }, unit = "px", decimals = 0)
    StudioSliderRow(tr("Zoom", "缩放"), pose.zoom * 100f, CameraPose.MIN_ZOOM * 100f..CameraPose.MAX_ZOOM * 100f,
        { set(pose.copy(zoom = it / 100f)) }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Rotation", "旋转"), pose.rotation, -360f..360f, { set(pose.copy(rotation = it)) }, unit = "°", decimals = 0)
    if (key != null) EaseRow(key.ease, tr) { ease -> onEdit { CameraFraming.update(it) { t -> t.with(key.copy(ease = ease)) } } }
}

/** The keyed frames (numbered from 1; tapping one moves the playhead there), and add or remove a key at the playhead. */
@Composable
private fun KeyframeRow(frames: List<Int>, frame: Int, keyed: Boolean, tr: (String, String) -> String, onFrame: (Int) -> Unit,
                        onAdd: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            frames.forEach { at -> StudioFilterChip(at == frame, { onFrame(at) }, label = { Text("${at + 1}") }) }
        }
        IconButton(onAdd, Modifier.size(32.dp), enabled = !keyed) { Icon(InkloomIcons.Plus, tr("Add keyframe", "添加关键帧"), Modifier.size(18.dp)) }
        IconButton(onRemove, Modifier.size(32.dp), enabled = keyed) { Icon(InkloomIcons.Minus, tr("Remove keyframe", "删除关键帧"), Modifier.size(18.dp)) }
    }
}

@Composable
private fun EaseRow(ease: KeyEase, tr: (String, String) -> String, onEase: (KeyEase) -> Unit) =
    StudioSegmented(listOf(tr("Linear", "线性"), tr("Ease", "缓入缓出")), ease.ordinal, { onEase(KeyEase.entries[it]) })
