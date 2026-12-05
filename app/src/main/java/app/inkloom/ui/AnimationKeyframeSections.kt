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
import app.inkloom.document.MotionKey
import app.inkloom.document.AnimationClock
import app.inkloom.document.LayerMotionEdits
import app.inkloom.document.LayerPose
import app.inkloom.document.PageCropTransform

/**
 * CSP's layer keyframes for [targets] (the animation folder and the selected layer): keys at the
 * playhead [frame], and the pose there. Changing a value keys it at the playhead.
 */
@Composable
internal fun LayerKeyframeSection(page: InkPage, targets: List<InkLayer>, frame: Int, tr: (String, String) -> String,
                                  onEdit: TimelineEdit, play: AnimationPlayState = AnimationPlayState(), onFrame: (Int) -> Unit) {
    if (targets.isEmpty()) return
    StudioSection(tr("Keyframes", "关键帧"))
    var chosen by remember(targets.map { it.id }) { mutableIntStateOf(targets.lastIndex) }
    val target = targets[chosen.coerceIn(0, targets.lastIndex)]
    if (targets.size > 1) StudioSegmented(targets.map { it.name }, chosen.coerceIn(0, targets.lastIndex), { chosen = it })
    val motion = target.motion
    // CSP's Enable keyframes on this layer: off, the keys are kept and nothing moves.
    StudioCheckRow(tr("Enable keyframes on this layer", "在此图层启用关键帧"), motion?.enabled == true, { on ->
        onEdit { current -> if (motion == null) LayerMotionEdits.setPose(current, target.id, frame, LayerPose.IDENTITY)
            else LayerMotionEdits.update(current, target.id) { it.copy(enabled = on) } }
    })
    if (motion?.enabled != true) return
    // CSP's Edit layers with active keyframes: draw on the layer unmoved, the others half see-through.
    StudioCheckRow(tr("Edit layers with active keyframes", "编辑启用了关键帧的图层"), play.editingKeyedLayer == target.id, { on ->
        play.editingKeyedLayer = if (on) target.id else null })
    val key = motion.keyAt(frame)
    // CSP's Copy, Cut and Paste of a keyframe (the one at the playhead), Paste at the playhead.
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ play.copiedKey = key }, Modifier.size(32.dp), enabled = key != null) { Icon(InkloomIcons.Copy, tr("Copy keyframe", "复制关键帧"), Modifier.size(18.dp)) }
        IconButton({ play.copiedKey = key; onEdit { LayerMotionEdits.update(it, target.id) { m -> m.without(frame) } } }, Modifier.size(32.dp), enabled = key != null) {
            Icon(InkloomIcons.Cut, tr("Cut keyframe", "剪切关键帧"), Modifier.size(18.dp))
        }
        IconButton({ play.copiedKey?.let { copied -> onEdit { AnimationKeyCommands.paste(it, target.id, frame, copied) } } }, Modifier.size(32.dp), enabled = play.copiedKey != null) {
            Icon(InkloomIcons.Clipboard, tr("Paste keyframe", "粘贴关键帧"), Modifier.size(18.dp))
        }
    }
    KeyframeRow(motion.keys.map { it.frame }, frame, key != null, tr, onFrame,
        onAdd = { onEdit { LayerMotionEdits.setPose(it, target.id, frame, motion.at(frame)) } },
        onRemove = { onEdit { LayerMotionEdits.update(it, target.id) { m -> m.without(frame) } } })
    // CSP's mask keyframes: an unlinked mask keeps its own keys, shown on their own row.
    if (target.mask?.linked == false) {
        androidx.compose.material3.Text(tr("Layer mask", "图层蒙版"), fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp))
        KeyframeRow(motion.maskKeys.map { it.frame }, frame, motion.maskKeyAt(frame) != null, tr, onFrame,
            onAdd = { onEdit { LayerMotionEdits.setMaskPose(it, target.id, frame, motion.maskAt(frame) ?: LayerPose.IDENTITY) } },
            onRemove = { onEdit { LayerMotionEdits.update(it, target.id) { m -> m.copy(maskKeys = m.maskKeys.filter { k -> k.frame != frame }) } } })
    }
    val pose = motion.at(frame)
    fun set(next: LayerPose) = onEdit { LayerMotionEdits.setPose(it, target.id, frame, next) }
    val w = PageCropTransform.visibleWidth(page); val h = PageCropTransform.visibleHeight(page)
    StudioSliderRow("X", pose.x, -w..w, { set(pose.copy(x = it)) }, unit = "px", decimals = 0)
    StudioSliderRow("Y", pose.y, -h..h, { set(pose.copy(y = it)) }, unit = "px", decimals = 0)
    StudioSliderRow(tr("Scale", "缩放"), pose.scale * 100f, 1f..400f, { set(pose.copy(scale = it / 100f)) }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Rotation", "旋转"), pose.rotation, -360f..360f, { set(pose.copy(rotation = it)) }, unit = "°", decimals = 0)
    StudioSliderRow(tr("Opacity", "不透明度"), pose.opacity * 100f, 0f..100f, { set(pose.copy(opacity = it / 100f)) }, unit = "%", decimals = 0)
    // CSP's centre of rotation, as a share of the page.
    StudioSliderRow(tr("Center of rotation X", "旋转中心 X"), pose.pivotX * 100f, 0f..100f, { set(pose.copy(pivotX = it / 100f)) }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Center of rotation Y", "旋转中心 Y"), pose.pivotY * 100f, 0f..100f, { set(pose.copy(pivotY = it / 100f)) }, unit = "%", decimals = 0)
    if (key != null) EaseRow(key.ease, tr) { ease -> onEdit { LayerMotionEdits.update(it, target.id) { m -> m.with(key.copy(ease = ease)) } } }
    // The Graph Editor: one value at a time, its keys dragged in time and value.
    var graphed by remember(target.id) { mutableIntStateOf(0) }
    val properties = listOf<Triple<String, (LayerPose) -> Float, (MotionKey, Float) -> MotionKey>>(
        Triple("X", { it.x }, { k, v -> k.copy(x = v) }), Triple("Y", { it.y }, { k, v -> k.copy(y = v) }),
        Triple(tr("Scale", "缩放"), { it.scale }, { k, v -> k.copy(scale = v.coerceIn(LayerPose.MIN_SCALE, LayerPose.MAX_SCALE)) }),
        Triple(tr("Rotation", "旋转"), { it.rotation }, { k, v -> k.copy(rotation = v) }),
        Triple(tr("Opacity", "不透明度"), { it.opacity }, { k, v -> k.copy(opacity = v.coerceIn(0f, 1f)) }))
    StudioSegmented(properties.map { it.first }, graphed, { graphed = it }, label = tr("Graph editor", "图表编辑器"))
    GraphEditorSwitches(key, tr)
    val (name, read, write) = properties[graphed]
    KeyframeGraph(name, AnimationClock.length(page, AnimationClock.WHOLE_PAGE), motion.keys.map { it.frame to read(it.pose) }, { read(motion.at(it)) },
        curves = motion.keys.associate { it.frame to (it.curve ?: KeyframeGraphCurves.default(it.ease)) },
        split = motion.keys.filter { it.split }.mapTo(hashSetOf()) { it.frame },
        snapX = LocalCanvasPreferences.current.animation.menu.graphSnapX, snapY = LocalCanvasPreferences.current.animation.menu.graphSnapY,
        onCurves = { changed -> onEdit { current -> LayerMotionEdits.update(current, target.id) { m -> changed.entries.fold(m) { acc, (at, curve) ->
            acc.keyAt(at)?.let { k -> acc.with(k.copy(curve = curve, ease = if (k.ease == KeyEase.HOLD) KeyEase.EASE else k.ease)) } ?: acc } } } }) { from, to, value ->
        onEdit { current -> LayerMotionEdits.update(current, target.id) { m ->
            val moved = m.keys.first { it.frame == from }
            m.without(from).with(write(moved, value).copy(frame = to))
        } }
    }
}

/** CSP's 2D camera: on or off, its keys, and where it looks at the playhead [frame]. */
@Composable
internal fun CameraKeyframeSection(page: InkPage, frame: Int, tr: (String, String) -> String, onEdit: TimelineEdit, onFrame: (Int) -> Unit) {
    val track = page.camera
    // CSP's 2D camera folder: the camera frames what it holds; the Object tool sets its frame on the canvas.
    StudioButton(tr("New 2D camera folder", "新建 2D 摄像机文件夹"), { onEdit { current ->
        val names = current.layers.mapTo(hashSetOf()) { it.name }
        val name = generateSequence(1) { it + 1 }.map { "2D camera folder $it" }.first { it !in names }
        current.copy(layers = current.layers + app.inkloom.document.InkLayer(name = name, role = app.inkloom.document.LayerRole.FOLDER, cameraFolder = true))
            .let { if (it.camera == null) CameraFraming.setPose(it, frame, CameraPose.IDENTITY) else it }
    } })
    StudioCheckRow(tr("Render 2D camera", "渲染 2D 摄像机"), page.transport.renderCamera, { on -> onEdit { it.copy(transport = it.transport.copy(renderCamera = on)) } })
    StudioCheckRow(tr("Show camera path", "显示摄像机路径"), page.transport.showCameraPath, { on -> onEdit { it.copy(transport = it.transport.copy(showCameraPath = on)) }; PerformedCommands.report(app.inkloom.settings.AnimationMenuCatalog.SHOW_CAMERA_PATH) })
    StudioSegmented(listOf(tr("Off", "关"), tr("Keyframes", "关键帧"), tr("All frames", "所有帧")), page.transport.fieldGuide.ordinal,
        { i -> onEdit { it.copy(transport = it.transport.copy(fieldGuide = app.inkloom.document.CameraFieldGuide.entries[i])) } }, label = tr("Field guide", "安全框"))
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

/** CSP's Keyframe interpolation: Linear, Smooth or Hold. */
@Composable
private fun EaseRow(ease: KeyEase, tr: (String, String) -> String, onEase: (KeyEase) -> Unit) =
    StudioSegmented(listOf(tr("Linear", "线性"), tr("Smooth", "平滑"), tr("Hold", "保持")), ease.ordinal, { onEase(KeyEase.entries[it]) },
        label = tr("Keyframe interpolation", "关键帧插值"))
