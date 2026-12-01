package app.inkloom.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.AnimationFrames
import app.inkloom.document.AnimationLabels
import app.inkloom.document.AnimationProject
import app.inkloom.document.AnimationTimelineEdits
import app.inkloom.document.InkPage
import app.inkloom.document.PageArea
import app.inkloom.document.PlaybackTimeDisplay

/**
 * CSP's animation project and timelines in the timeline: the timeline in use (Manage timeline), Change
 * frame rate, Go to timeline label, the output frame (inside the page, which is the overflow frame),
 * the title-safe area, the playback time display and the start frame.
 */
@Composable
internal fun AnimationProjectSection(page: InkPage, rate: Int, tr: (String, String) -> String, onEdit: TimelineEdit) {
    var managing by remember { mutableStateOf(false) }
    var changingRate by remember { mutableStateOf(false) }
    var timelineMenu by remember { mutableStateOf(false) }
    var labelMenu by remember { mutableStateOf(false) }
    val timelines = AnimationTimelineEdits.list(page)
    StudioDropdownField(page.timelines.currentName, timelineMenu, { timelineMenu = it }, label = tr("Timeline", "时间轴")) {
        timelines.forEach { (id, name) -> StudioMenuItem(text = { Text(name) }, onClick = { timelineMenu = false; onEdit { AnimationTimelineEdits.switchTo(it, id) } }) }
        StudioMenuItem(text = { Text(tr("Manage timeline…", "管理时间轴…")) }, onClick = { timelineMenu = false; managing = true })
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        StudioButton(tr("Change frame rate…", "更改帧率…"), { changingRate = true })
        if (page.timelineLabels.isNotEmpty()) androidx.compose.foundation.layout.Box {
            StudioButton(tr("Go to timeline label", "转到时间轴标签"), { labelMenu = true })
            androidx.compose.material3.DropdownMenu(labelMenu, { labelMenu = false }) {
                page.timelineLabels.forEach { label ->
                    StudioMenuItem(text = { Text(label.text) }, onClick = { labelMenu = false; onEdit { AnimationFrames.goTo(it, label.frame) } })
                }
            }
        }
    }
    val project = page.animationProject
    fun set(next: AnimationProject) = onEdit { it.copy(animationProject = next) }
    StudioSegmented(listOf(tr("Frames", "帧数"), tr("Seconds + frames", "秒+帧"), tr("Timecode", "时间码")), project.playbackTime.ordinal,
        { set(project.copy(playbackTime = PlaybackTimeDisplay.entries[it])) }, label = tr("Playback time", "播放时间"))
    StudioSegmented(listOf("0", "1"), project.startFrame.coerceIn(0, 1), { set(project.copy(startFrame = it)) }, label = tr("Start frame", "开始帧"))
    // The output frame as margins inside the page (the overflow frame).
    val frame = project.outputFrame
    StudioSliderRow(tr("Output frame width", "输出框宽度"), (frame.right - frame.left) * 100f, 10f..100f, { v ->
        val half = v / 200f; set(project.copy(outputFrame = frame.copy(left = .5f - half, right = .5f + half)))
    }, unit = "%", decimals = 0)
    StudioSliderRow(tr("Output frame height", "输出框高度"), (frame.bottom - frame.top) * 100f, 10f..100f, { v ->
        val half = v / 200f; set(project.copy(outputFrame = frame.copy(top = .5f - half, bottom = .5f + half)))
    }, unit = "%", decimals = 0)
    StudioCheckRow(tr("Title-safe area", "标题安全区"), project.titleSafe != null, { on ->
        set(project.copy(titleSafe = if (on) inset(frame, .1f) else null))
    })
    project.titleSafe?.let { safe ->
        val margin = ((safe.left - frame.left) / (frame.right - frame.left).coerceAtLeast(.01f) * 100f).coerceIn(0f, 45f)
        StudioSliderRow(tr("Title-safe margin", "标题安全区边距"), margin, 0f..45f, { v -> set(project.copy(titleSafe = inset(frame, v / 100f))) }, unit = "%", decimals = 0)
    }
    if (managing) ManageTimelineDialog(page, tr, onEdit) { managing = false }
    if (changingRate) ChangeFrameRateDialog(rate, tr, { managingRate -> changingRate = managingRate }) { fps, keep -> onEdit { AnimationTimelineEdits.changeFrameRate(it, fps, keep) } }
}

/** [frame] with [share] of its width and height left as a margin on each side. */
private fun inset(frame: PageArea, share: Float): PageArea {
    val w = frame.right - frame.left; val h = frame.bottom - frame.top
    return PageArea(frame.left + w * share, frame.top + h * share, frame.right - w * share, frame.bottom - h * share)
}

/** CSP's Manage timeline: the list, New timeline, Duplicate, Delete, Change settings (the name) and Move up / down. */
@Composable
private fun ManageTimelineDialog(page: InkPage, tr: (String, String) -> String, onEdit: TimelineEdit, onClose: () -> Unit) {
    var chosen by remember { mutableStateOf(page.timelines.currentId) }
    val timelines = AnimationTimelineEdits.list(page)
    var name by remember(chosen) { mutableStateOf(timelines.firstOrNull { it.first == chosen }?.second.orEmpty()) }
    StudioDialog(onDismissRequest = onClose, title = { Text(tr("Manage timeline", "管理时间轴")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            timelines.forEach { (id, label) ->
                Text(label, Modifier.fillMaxWidth().clickable { chosen = id }.padding(vertical = 6.dp),
                    fontSize = 13.sp, color = if (id == chosen) androidx.compose.material3.MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Unspecified)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Name", "名称"), Modifier.width(72.dp), fontSize = 12.sp)
                StudioTextField(name, { name = it.take(40) }, tr("Timeline name", "时间轴名称"), Modifier.weight(1f))
                StudioButton(tr("Change settings", "更改设置"), { onEdit { p -> AnimationTimelineEdits.rename(p, chosen, name.trim()) } }, enabled = name.isNotBlank())
            }
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                fun nextName() = generateSequence(1) { it + 1 }.map { "Timeline $it" }.first { n -> timelines.none { it.second == n } }
                StudioButton(tr("New timeline", "新建时间轴"), { onEdit { AnimationTimelineEdits.add(it, nextName()) } })
                StudioButton(tr("Duplicate", "复制"), { onEdit { AnimationTimelineEdits.duplicate(it, nextName()) } })
                StudioButton(tr("Delete", "删除"), { onEdit { AnimationTimelineEdits.delete(it, chosen) } }, enabled = timelines.size > 1)
                StudioButton(tr("Move up", "上移"), { onEdit { AnimationTimelineEdits.move(it, chosen, -1) } })
                StudioButton(tr("Move down", "下移"), { onEdit { AnimationTimelineEdits.move(it, chosen, 1) } })
            }
        }
    }, confirmButton = { TextButton(onClose) { Text(tr("Close", "关闭")) } })
}

/** CSP's Change frame rate, with Change total number of frames to keep the running time. */
@Composable
private fun ChangeFrameRateDialog(rate: Int, tr: (String, String) -> String, onOpen: (Boolean) -> Unit, onApply: (Int, Boolean) -> Unit) {
    var fps by remember { mutableStateOf(rate) }
    var keep by remember { mutableStateOf(true) }
    StudioDialog(onDismissRequest = { onOpen(false) }, title = { Text(tr("Change frame rate", "更改帧率")) }, text = {
        Column {
            StudioSliderRow(tr("Frame rate", "帧率"), fps.toFloat(), 1f..60f, { fps = it.toInt() }, unit = "fps", decimals = 0)
            StudioCheckRow(tr("Change total number of frames", "更改总帧数"), keep, { keep = it })
        }
    }, confirmButton = { TextButton({ onApply(fps, keep); onOpen(false) }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton({ onOpen(false) }) { Text(tr("Cancel", "取消")) } })
}

/** CSP's Create timeline label / Create track label: the text, and for a track label a range of frames. */
@Composable
internal fun AnimationLabelDialog(title: String, ranged: Boolean, tr: (String, String) -> String, onDismiss: () -> Unit, onCreate: (String, Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    var range by remember { mutableStateOf(false) }
    var length by remember { mutableStateOf(2) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(title) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StudioTextField(text, { text = it.take(60) }, tr("Label", "标签"), Modifier.fillMaxWidth())
            if (ranged) {
                StudioCheckRow(tr("Range", "范围"), range, { range = it })
                if (range) StudioSliderRow(tr("Frames", "帧数"), length.toFloat(), 2f..120f, { length = it.toInt() }, decimals = 0)
            }
        }
    }, confirmButton = { TextButton({ onCreate(text, if (range) length else 1); onDismiss() }, enabled = text.isNotBlank()) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

/** Creates a timeline label at [frame], telling the user when the text is already a label. */
internal fun createTimelineLabel(onEdit: TimelineEdit, frame: Int, text: String, taken: () -> Unit) {
    var refused = false
    onEdit { page -> AnimationLabels.createTimelineLabel(page, frame, text) ?: null.also { refused = true } }
    if (refused) taken()
}

/**
 * Timeline edits with CSP's Automatically extend clip length: when an edit puts cels past the page
 * timeline's end, the end moves out to them.
 */
internal fun animationEdit(onEdit: TimelineEdit): TimelineEdit = { change ->
    onEdit { page -> change(page)?.let { next -> app.inkloom.document.AnimationClipLength.extended(page, next, ActiveCanvasPreferences.value.animation.autoExtendClip) } }
}
