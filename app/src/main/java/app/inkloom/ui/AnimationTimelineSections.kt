package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.document.AnimationCelNavigation
import app.inkloom.document.AnimationEdits
import app.inkloom.document.AnimationFolder
import app.inkloom.document.AnimationLightTable
import app.inkloom.document.AnimationNames
import app.inkloom.document.CelCommand
import app.inkloom.document.InkPage
import app.inkloom.document.LightTable
import app.inkloom.document.OnionSkin
import app.inkloom.settings.CommandCatalog

/** A page edit from the timeline, applied at once as one undo step. */
internal typealias TimelineEdit = ((InkPage) -> InkPage?) -> Unit

/**
 * Runs a cel command on [folderId] and selects the cel it shows; the edit runs synchronously, so the
 * shown cel is known when it returns.
 */
internal fun runTimelineCelCommand(onEdit: TimelineEdit, folderId: String, command: CelCommand, names: AnimationNames, onSelectCel: (String) -> Unit) {
    var shown: String? = null
    onEdit { page -> AnimationCelNavigation.run(page, null, command, names, folderId)?.also { shown = it.second }?.first }
    shown?.let(onSelectCel)
}

/** Previous cel, next cel and new cel, as icon buttons. */
@Composable
internal fun AnimationCelButtons(animation: AnimationFolder, tr: (String, String) -> String, onCommand: (CelCommand) -> Unit) {
    val several = animation.cels.map { it.layerId }.distinct().size > 1
    TimelineIconButton(InkloomIcons.ChevronLeft, tr("Previous cel", "上一个赛璐"), several) { onCommand(CelCommand.PREVIOUS) }
    TimelineIconButton(InkloomIcons.ChevronRight, tr("Next cel", "下一个赛璐"), several) { onCommand(CelCommand.NEXT) }
    TimelineIconButton(InkloomIcons.Plus, tr("New cel", "新建赛璐"), true) { onCommand(CelCommand.NEW) }
}

/** CSP's Timeline transport: Go to start, previous frame, Play/Stop, next frame, Go to end and Loop play. */
@Composable
internal fun AnimationTransportButtons(playing: Boolean, loop: Boolean, tr: (String, String) -> String, enabled: Boolean, onCommand: (String) -> Unit) {
    TimelineIconButton(InkloomIcons.SkipStart, tr("Go to start", "移到开头"), enabled) { onCommand(CommandCatalog.ANIMATION_GO_TO_START) }
    TimelineIconButton(InkloomIcons.FramePrevious, tr("Go to previous frame", "移到上一帧"), enabled) { onCommand(CommandCatalog.ANIMATION_PREVIOUS_FRAME) }
    TimelineIconButton(if (playing) InkloomIcons.Stop else InkloomIcons.Play, tr("Play/Stop", "播放/停止"), enabled) { onCommand(CommandCatalog.ANIMATION_PLAY_STOP) }
    TimelineIconButton(InkloomIcons.FrameNext, tr("Go to next frame", "移到下一帧"), enabled) { onCommand(CommandCatalog.ANIMATION_NEXT_FRAME) }
    TimelineIconButton(InkloomIcons.SkipEnd, tr("Go to end", "移到末尾"), enabled) { onCommand(CommandCatalog.ANIMATION_GO_TO_END) }
    val colors = MaterialTheme.colorScheme
    IconButton({ onCommand(CommandCatalog.ANIMATION_LOOP_PLAY) }, Modifier.size(32.dp).semantics { selected = loop }) {
        Icon(InkloomIcons.Loop, tr("Loop play", "循环播放"), Modifier.size(18.dp), tint = if (loop) colors.primary else colors.onSurfaceVariant)
    }
}

/** The onion skin's previous and next tint colours. */
@Composable
internal fun OnionSkinColors(skin: OnionSkin, tr: (String, String) -> String, onChange: (OnionSkin) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tr("Onion skin colors", "洋葱皮颜色"), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        val previous = tr("Previous cels color", "之前的赛璐颜色")
        val next = tr("Next cels color", "之后的赛璐颜色")
        Box(Modifier.semantics { contentDescription = previous }) {
            BrushColorPicker(skin.previousArgb.toInt(), { onChange(skin.copy(previousArgb = it.toLong() and 0xffffffffL)) }, square = true)
        }
        Box(Modifier.semantics { contentDescription = next }) {
            BrushColorPicker(skin.nextArgb.toInt(), { onChange(skin.copy(nextArgb = it.toLong() and 0xffffffffL)) }, square = true)
        }
    }
}

/** CSP's light table: on or off, how faint, and the drawings pinned to it. */
@Composable
internal fun AnimationLightTableSection(page: InkPage, folderId: String, animation: AnimationFolder, tr: (String, String) -> String, onEdit: TimelineEdit) {
    val table = animation.lightTable
    fun change(edit: (LightTable) -> LightTable) = onEdit { current -> AnimationEdits.update(current, folderId) { it.copy(lightTable = edit(it.lightTable)) } }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StudioCheckRow(tr("Light table", "透写台"), table.shown, { on -> change { it.copy(shown = on) } }, Modifier.weight(1f))
        var picking by remember { mutableStateOf(false) }
        val candidates = AnimationLightTable.candidates(page).filter { it.id !in table.layerIds && it.id != animation.current }
        Box {
            TimelineIconButton(InkloomIcons.Pin, tr("Pin layer", "固定图层"), candidates.isNotEmpty()) { picking = true }
            DropdownMenu(picking, { picking = false }) {
                candidates.forEach { layer ->
                    StudioMenuItem(text = { Text(layer.name) }, onClick = { picking = false; change { it.toggled(layer.id) } })
                }
            }
        }
    }
    if (!table.shown) return
    StudioSliderRow(tr("Light table opacity", "透写台不透明度"), table.opacity * 100f, LightTable.MIN_OPACITY * 100f..100f,
        { v -> change { it.copy(opacity = v / 100f) } }, unit = "%", decimals = 0)
    val pinned = table.layerIds.mapNotNull { id -> page.layers.firstOrNull { it.id == id } }
    if (pinned.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        // Tapping a pinned drawing unpins it.
        pinned.forEach { layer ->
            StudioFilterChip(true, { change { it.toggled(layer.id) } }, label = { Text(layer.name) },
                trailingIcon = { Icon(InkloomIcons.Close, tr("Unpin", "取消固定"), Modifier.size(14.dp)) })
        }
    }
}

@Composable
private fun TimelineIconButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(32.dp), enabled = enabled) { Icon(icon, label, Modifier.size(18.dp)) }
}
