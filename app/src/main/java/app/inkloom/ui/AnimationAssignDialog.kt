package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationFrames
import app.inkloom.document.AnimationTrack
import app.inkloom.document.InkPage

/**
 * CSP's Assign multiple cels, by cel name: the start and end cel (in layer order, from the
 * bottom), frames per cel, repeats or Repeat to end, empty frames between cels and cel numbers
 * to skip, assigned from [frame] on.
 */
@Composable
internal fun AssignMultipleCelsDialog(page: InkPage, folderId: String, frame: Int, tr: (String, String) -> String,
                                      onEdit: TimelineEdit, onDismiss: () -> Unit) {
    val cels = page.layers.filter { it.parentId == folderId }
    if (cels.isEmpty()) { onDismiss(); return }
    var first by remember { mutableIntStateOf(0) }
    var last by remember { mutableIntStateOf(cels.lastIndex) }
    var frames by remember { mutableIntStateOf(1) }
    var repeats by remember { mutableIntStateOf(1) }
    var toEnd by remember { mutableStateOf(false) }
    var gap by remember { mutableIntStateOf(0) }
    var skip by remember { mutableIntStateOf(0) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Assign multiple cels", "指定多个赛璐")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CelPicker(tr("Start cel", "开始赛璐"), cels.map { it.name }, first) { first = it; last = maxOf(last, it) }
            CelPicker(tr("End cel", "结束赛璐"), cels.map { it.name }, last) { last = it; first = minOf(first, it) }
            StudioSliderRow(tr("Number of frames", "帧数"), frames.toFloat(), 1f..24f, { frames = it.roundToIntSafe() }, decimals = 0)
            StudioCheckRow(tr("Repeat to end", "重复到最后"), toEnd, { toEnd = it })
            if (!toEnd) StudioSliderRow(tr("Number of repeats", "重复次数"), repeats.toFloat(), 1f..24f, { repeats = it.roundToIntSafe() }, decimals = 0)
            StudioSliderRow(tr("Empty frames between cels", "赛璐间空白帧"), gap.toFloat(), 0f..24f, { gap = it.roundToIntSafe() }, decimals = 0)
            StudioSliderRow(tr("Skip cel numbers", "跳过赛璐编号"), skip.toFloat(), 0f..8f, { skip = it.roundToIntSafe() }, decimals = 0)
        }
    }, confirmButton = {
        TextButton({
            val chosen = cels.subList(first, last + 1).filterIndexed { i, _ -> i % (skip + 1) == 0 }.map { it.id }
            onEdit { current ->
                AnimationTrack.assignMultiple(current, folderId, frame, chosen, frames, repeats, gap,
                    until = if (toEnd) AnimationFrames.end(current) else null)
            }
            onDismiss()
        }) { Text(tr("OK", "确定")) }
    }, dismissButton = { TextButton(onDismiss) { Text(tr("Cancel", "取消")) } })
}

@Composable
private fun CelPicker(label: String, names: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    StudioDropdownField(names[selected], open, { open = it }, Modifier, label) {
        names.forEachIndexed { index, name -> StudioMenuItem(text = { Text(name) }, onClick = { open = false; onSelect(index) }) }
    }
}

private fun Float.roundToIntSafe(): Int = kotlin.math.round(this).toInt()
