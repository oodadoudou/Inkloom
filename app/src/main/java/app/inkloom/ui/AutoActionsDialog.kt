package app.inkloom.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.AutoAction
import app.inkloom.settings.AutoActionSet
import app.inkloom.settings.AutoActionSetFile
import app.inkloom.settings.AutoActions
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer
import java.util.UUID

/**
 * The editor's auto actions: the dialog from the Actions menu, and while recording, a small badge
 * with the step count and a stop button. A stopped recording becomes a new auto action in the set shown.
 */
@Composable
internal fun AutoActionsHost(host: EditorCommandHost, settings: AppSettings, onSettingsChange: (AppSettings) -> Unit, modifier: Modifier = Modifier) {
    val language = LocalUiLanguage.current
    host.recording?.let { steps ->
        Surface(modifier, shape = RoundedCornerShape(8.dp), color = Paper, shadowElevation = 4.dp) {
            Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(InkloomIcons.Dot, null, Modifier.size(14.dp), tint = Accent)
                Text("${steps.size}", fontSize = 13.sp, color = Ink)
                IconButton(onClick = {
                    val (recorded, values) = host.stopRecordingWithSettings()
                    if (recorded.isNotEmpty()) onSettingsChange(settings.copy(autoActions = AutoActions.withAction(settings.autoActions,
                        AutoAction(UUID.randomUUID().toString(), AutoActions.nextName(settings.autoActions, language.text("Auto action", "自动动作")), recorded,
                            set = host.autoActionSet, settings = values))))
                    host.autoActionsOpen = true
                }) { Icon(InkloomIcons.Square, tr("Stop recording", "停止录制"), Modifier.size(18.dp)) }
            }
        }
    }
    if (host.autoActionsOpen) AutoActionsDialog(
        settings = settings,
        set = host.autoActionSet,
        onSet = { host.autoActionSet = it },
        onChange = { actions, sets -> onSettingsChange(settings.copy(autoActions = AutoActions.normalize(actions), autoActionSets = AutoActions.normalizeSets(sets))) },
        onPlay = { id, from -> host.autoActionsOpen = false; host.play(id, from) },
        onRecord = { host.autoActionsOpen = false; host.startRecording() },
        onDismiss = { host.autoActionsOpen = false },
    )
}

@Composable
internal fun AutoActionsDialog(settings: AppSettings, set: String, onSet: (String) -> Unit, onChange: (List<AutoAction>, List<AutoActionSet>) -> Unit,
    onPlay: (String, Int) -> Unit, onRecord: () -> Unit, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    val context = LocalContext.current
    val actions = settings.autoActions
    val declared = settings.autoActionSets
    val sets = AutoActions.sets(declared, actions, language.text("Default", "默认"))
    val current = sets.firstOrNull { it.id == set } ?: sets.first()
    val registerMaterial = rememberPaletteMaterialRegistration()
    val shown = AutoActions.inSet(actions, current.id)
    fun update(next: List<AutoAction>) = onChange(next, declared)
    var expanded by remember { mutableStateOf<String?>(null) }
    // The step Play starts at: an action's id and the step's index.
    var selected by remember { mutableStateOf<Pair<String, Int>?>(null) }
    var addingTo by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    val failed = language.text("Could not read the auto action set", "无法读取自动动作集")
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(AutoActionSetFile.MIME_TYPE)) { uri ->
        if (uri != null) runCatching {
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(AutoActionSetFile.encode(current.name, shown)) }
        }.onFailure { Toast.makeText(context, language.text("Could not save the auto action set", "无法保存自动动作集"), Toast.LENGTH_SHORT).show() }
    }
    // CSP's own .laf set file, besides Inkloom's.
    val lafExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) runCatching {
            val bytes = app.inkloom.settings.AutoActionFile.encode(app.inkloom.settings.AutoActionFile.of(current.name, shown))
            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
        }.onFailure { Toast.makeText(context, language.text("Could not save the auto action set", "无法保存自动动作集"), Toast.LENGTH_SHORT).show() }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val bytes = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readAtMost(app.inkloom.settings.AutoActionFile.MAX_FILE_BYTES + 1) }
            val file = if (app.inkloom.settings.AutoActionFile.looksLike(bytes)) {
                require(bytes.size <= app.inkloom.settings.AutoActionFile.MAX_FILE_BYTES) { "Too large" }
                app.inkloom.settings.AutoActionFile.actions(app.inkloom.settings.AutoActionFile.decode(bytes)).let { (name, list) -> AutoActionSetFile.Content(name, list) }
            } else AutoActionSetFile.decode(bytes).getOrThrow()
            val id = UUID.randomUUID().toString()
            val name = file.name.ifBlank { AutoActions.nextSetName(sets, language.text("Set", "集")) }
            onChange(AutoActions.withImported(actions, file.actions, id) { UUID.randomUUID().toString() }, AutoActions.withSet(declared, AutoActionSet(id, name)))
            onSet(id)
        }.onFailure { Toast.makeText(context, failed, Toast.LENGTH_SHORT).show() }
    }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SetTabs(sets.map { it.name }, sets.indexOfFirst { it.id == current.id }, { onSet(sets[it].id); expanded = null; selected = null }, Modifier.weight(1f))
                Box {
                    IconButton(onClick = { menu = true }) { Icon(InkloomIcons.MoreVertical, tr("Sets", "集"), Modifier.size(18.dp)) }
                    DropdownMenu(menu, { menu = false }, shape = RoundedCornerShape(10.dp)) {
                        StudioMenuItem(text = { Text(tr("New set", "新建集")) }, enabled = sets.size < AutoActions.MAX_SETS, onClick = {
                            menu = false
                            val id = UUID.randomUUID().toString()
                            onChange(actions, AutoActions.withSet(declared, AutoActionSet(id, AutoActions.nextSetName(sets, language.text("Set", "集")))))
                            onSet(id)
                        })
                        StudioMenuItem(text = { Text(tr("Rename set", "重命名集")) }, onClick = { menu = false; renaming = current.name })
                        StudioMenuItem(text = { Text(tr("Delete set", "删除集")) }, enabled = current.id != AutoActions.DEFAULT_SET, onClick = {
                            menu = false
                            val (left, kept) = AutoActions.withoutSet(declared, actions, current.id)
                            onChange(kept, left)
                            onSet(AutoActions.DEFAULT_SET)
                        })
                        StudioMenuItem(text = { Text(tr("Export set", "导出集")) }, enabled = shown.isNotEmpty(),
                            onClick = { menu = false; exporter.launch("${current.name}.${AutoActionSetFile.FILE_EXTENSION}") })
                        StudioMenuItem(text = { Text(tr("Export set (.laf)", "导出集 (.laf)")) }, enabled = shown.isNotEmpty(),
                            onClick = { menu = false; lafExporter.launch("${current.name}.${app.inkloom.settings.AutoActionFile.FILE_EXTENSION}") })
                        StudioMenuItem(text = { Text(tr("Import set", "导入集")) }, onClick = { menu = false; importer.launch(arrayOf(AutoActionSetFile.MIME_TYPE, "*/*")) })
                        registerMaterial?.let { register -> StudioMenuItem(text = { Text(tr("Register set as material", "将集登记为素材")) }, enabled = shown.isNotEmpty(),
                            onClick = { menu = false; register { library, hooks -> MaterialPayloads.registerAutoActions(library, hooks, current, current.name) } }) }
                    }
                }
            }
        },
        dismissButton = {
            Row {
                IconButton(onClick = {
                    val id = UUID.randomUUID().toString()
                    update(actions + AutoAction(id, AutoActions.nextName(actions, language.text("Auto action", "自动动作")), set = current.id))
                    expanded = id
                }) { Icon(InkloomIcons.Plus, tr("New auto action", "新建自动动作")) }
                IconButton(onClick = { onSet(current.id); onRecord() }) { Icon(InkloomIcons.Dot, tr("Record", "录制"), tint = Accent) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) { ACTION_ROW.dp.toPx() }
                var dragging by remember { mutableStateOf<Pair<String, Float>?>(null) }
                shown.forEachIndexed { position, action ->
                    val open = expanded == action.id
                    val shift = dragging?.takeIf { it.first == action.id }?.second ?: 0f
                    Row(Modifier.heightIn(min = ACTION_ROW.dp).graphicsLayer { translationY = shift }, verticalAlignment = Alignment.CenterVertically) {
                        Icon(InkloomIcons.Grip, tr("Move", "移动"), Modifier.size(18.dp).reorderDrag(
                            onDrag = { dy -> dragging = action.id to ((dragging?.second ?: 0f) + dy) },
                            onEnd = {
                                val moved = dragging?.second ?: 0f
                                dragging = null
                                val to = position + kotlin.math.round(moved / rowHeight).toInt()
                                if (to != position) update(AutoActions.movedAction(actions, action.id, to))
                            }), tint = MutedInk)
                        IconButton(onClick = { expanded = if (open) null else action.id; selected = null }) {
                            Icon(if (open) InkloomIcons.ChevronUp else InkloomIcons.ChevronDown, tr("Steps", "步骤"), Modifier.size(18.dp))
                        }
                        StudioOutlinedTextField(action.name, { name -> update(actions.map { if (it.id == action.id) it.copy(name = name.take(AutoActions.MAX_NAME_LENGTH)) else it }) },
                            Modifier.weight(1f), singleLine = true)
                        // Play starts at the step picked in this action, or at its first.
                        val from = selected?.takeIf { it.first == action.id }?.second ?: 0
                        IconButton(onClick = { onPlay(action.id, from) }, enabled = action.playable(from).isNotEmpty()) {
                            Icon(InkloomIcons.Triangle, tr("Play", "播放"), Modifier.size(18.dp).rotate(90f))
                        }
                        AutoActionMenu(action, sets.filter { it.id != current.id }, onDuplicate = {
                            update(AutoActions.duplicated(actions, action.id, UUID.randomUUID().toString(), AutoActions.nextName(actions, action.name)))
                        }, onToSet = { set, copy ->
                            update(AutoActions.toSet(actions, action.id, set, if (copy) UUID.randomUUID().toString() else null))
                        }, onDelete = { update(AutoActions.without(actions, action.id)) })
                    }
                    if (open) AutoActionSteps(action, settings, selected?.takeIf { it.first == action.id }?.second,
                        onSelect = { index -> selected = if (selected == action.id to index) null else action.id to index },
                        onAction = { changed -> update(actions.map { if (it.id == action.id) changed else it }); selected = null },
                        onToggle = { index -> update(actions.map { if (it.id == action.id) AutoActions.toggledStep(it, index) else it }) },
                        onAdd = { addingTo = action.id })
                    HorizontalDivider(color = OutlineSoft)
                }
            }
        },
    )
    addingTo?.let { target ->
        CommandPickerDialog(settings, exclude = setOf(CommandCatalog.AUTO_ACTIONS, CommandCatalog.autoActionCommandId(target)),
            onPick = { id ->
                if (id != null) update(actions.map { if (it.id == target) it.copy(steps = (it.steps + id).take(AutoActions.MAX_STEPS)) else it })
                addingTo = null
            },
            onDismiss = { addingTo = null })
    }
    renaming?.let { name ->
        StudioDialog(onDismissRequest = { renaming = null },
            confirmButton = { TextButton(onClick = {
                onChange(actions, AutoActions.withSet(declared, AutoActionSet(current.id, name.trim().ifEmpty { current.name })))
                renaming = null
            }) { Text(tr("OK", "确定")) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(tr("Cancel", "取消")) } },
            text = { StudioOutlinedTextField(name, { renaming = it.take(AutoActions.MAX_NAME_LENGTH) }, Modifier.fillMaxWidth(), singleLine = true) })
    }
}

/** Duplicate, move or copy to another set, and delete: CSP's Auto Action palette menu for one action. */
@Composable
private fun AutoActionMenu(action: AutoAction, others: List<AutoActionSet>, onDuplicate: () -> Unit, onToSet: (String, Boolean) -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    // Picking a set for a move (false) or a copy (true).
    var picking by remember { mutableStateOf<Boolean?>(null) }
    Box {
        IconButton(onClick = { open = true }) { Icon(InkloomIcons.MoreVertical, "${tr("Auto action", "自动动作")} ${action.name}", Modifier.size(18.dp)) }
        DropdownMenu(open, { open = false; picking = null }, shape = RoundedCornerShape(10.dp)) {
            val copying = picking
            if (copying == null) {
                StudioMenuItem(text = { Text(tr("Duplicate", "复制")) }, onClick = { open = false; onDuplicate() })
                StudioMenuItem(text = { Text(tr("Move to set", "移动到集")) }, enabled = others.isNotEmpty(), onClick = { picking = false })
                StudioMenuItem(text = { Text(tr("Copy to set", "复制到集")) }, enabled = others.isNotEmpty(), onClick = { picking = true })
                StudioMenuItem(text = { Text(tr("Delete", "删除")) }, onClick = { open = false; onDelete() })
            } else others.forEach { set ->
                StudioMenuItem(text = { Text(set.name) }, onClick = { open = false; picking = null; onToSet(set.id, copying) })
            }
        }
    }
}

/**
 * An action's steps: each with its run switch, its "change settings" switch where the step has a
 * dialog, and a handle to drag it to another place; a tap picks the step Play starts at.
 */
@Composable
private fun AutoActionSteps(action: AutoAction, settings: AppSettings, selected: Int?, onSelect: (Int) -> Unit, onAction: (AutoAction) -> Unit,
    onToggle: (Int) -> Unit, onAdd: () -> Unit) {
    val language = LocalUiLanguage.current
    val rowHeight = with(androidx.compose.ui.platform.LocalDensity.current) { STEP_ROW.dp.toPx() }
    var dragging by remember { mutableStateOf<Pair<Int, Float>?>(null) }
    Column(Modifier.padding(start = 12.dp)) {
        action.steps.forEachIndexed { index, id ->
            val spec = CommandCatalog.find(id, settings.autoActions)
            val on = index !in action.skipped
            val tint = if (spec != null && on) Ink else MutedInk
            val shift = dragging?.takeIf { it.first == index }?.second ?: 0f
            Row(Modifier.fillMaxWidth().heightIn(min = STEP_ROW.dp).graphicsLayer { translationY = shift }.clip(RoundedCornerShape(8.dp))
                .background(if (selected == index) SageContainer else Color.Transparent).clickable { onSelect(index) },
                verticalAlignment = Alignment.CenterVertically) {
                Icon(InkloomIcons.Grip, tr("Move", "移动"), Modifier.size(16.dp).reorderDrag(
                    onDrag = { dy -> dragging = index to ((dragging?.second ?: 0f) + dy) },
                    onEnd = {
                        val moved = dragging?.second ?: 0f
                        dragging = null
                        val to = (index + kotlin.math.round(moved / rowHeight).toInt()).coerceIn(0, action.steps.lastIndex)
                        if (to != index) onAction(AutoActions.movedStep(action, index, to))
                    }), tint = MutedInk)
                IconButton(onClick = { onToggle(index) }, Modifier.size(32.dp)) {
                    Icon(if (on) InkloomIcons.CheckBox else InkloomIcons.Square, if (on) tr("On", "开") else tr("Off", "关"), Modifier.size(16.dp), tint = tint)
                }
                Icon(spec?.let { commandIcon(it) } ?: InkloomIcons.Alert, null, Modifier.size(16.dp), tint = tint)
                Text(spec?.let { commandLabel(it, settings, language) } ?: id, Modifier.weight(1f).padding(start = 8.dp), fontSize = 13.sp, color = tint, maxLines = 1)
                if (spec?.filterKind != null) {
                    val asking = index in action.asking
                    IconButton(onClick = { onAction(AutoActions.toggledAsking(action, index)) }, Modifier.size(32.dp)) {
                        Icon(InkloomIcons.Sliders, tr("Change settings", "变更设置"), Modifier.size(16.dp), tint = if (asking) Accent else MutedInk.copy(alpha = .45f))
                    }
                }
                IconButton(onClick = { onAction(AutoActions.withoutStep(action, index)) }, Modifier.size(32.dp)) {
                    Icon(InkloomIcons.Close, tr("Remove", "移除"), Modifier.size(16.dp))
                }
            }
        }
        IconButton(onClick = onAdd) { Icon(InkloomIcons.Plus, tr("Add step", "添加步骤"), Modifier.size(18.dp)) }
    }
}

/** A drag handle: reports each vertical movement and the end of the drag. */
private fun Modifier.reorderDrag(onDrag: (Float) -> Unit, onEnd: () -> Unit): Modifier = composed {
    val drag by rememberUpdatedState(onDrag)
    val end by rememberUpdatedState(onEnd)
    pointerInput(Unit) {
        detectDragGestures(onDragEnd = { end() }, onDragCancel = { end() }) { change, amount -> change.consume(); drag(amount.y) }
    }.padding(horizontal = 6.dp)
}

private const val ACTION_ROW = 56
private const val STEP_ROW = 36

/** Reads up to a little past [limit] bytes, so a file that is too large is refused without being loaded whole. */
private fun java.io.InputStream.readAtMost(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8 * 1024)
    while (output.size() <= limit) {
        val count = read(buffer)
        if (count < 0) break
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
