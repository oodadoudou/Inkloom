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
                    val recorded = host.stopRecording()
                    if (recorded.isNotEmpty()) onSettingsChange(settings.copy(autoActions = AutoActions.withAction(settings.autoActions,
                        AutoAction(UUID.randomUUID().toString(), AutoActions.nextName(settings.autoActions, language.text("Auto action", "自动动作")), recorded, set = host.autoActionSet))))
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
private fun AutoActionsDialog(settings: AppSettings, set: String, onSet: (String) -> Unit, onChange: (List<AutoAction>, List<AutoActionSet>) -> Unit,
    onPlay: (String, Int) -> Unit, onRecord: () -> Unit, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    val context = LocalContext.current
    val actions = settings.autoActions
    val declared = settings.autoActionSets
    val sets = AutoActions.sets(declared, actions, language.text("Default", "默认"))
    val current = sets.firstOrNull { it.id == set } ?: sets.first()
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
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching {
            val bytes = checkNotNull(context.contentResolver.openInputStream(uri)).use { it.readAtMost(AutoActionSetFile.MAX_FILE_BYTES + 1) }
            val file = AutoActionSetFile.decode(bytes).getOrThrow()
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
                        StudioMenuItem(text = { Text(tr("Import set", "导入集")) }, onClick = { menu = false; importer.launch(arrayOf(AutoActionSetFile.MIME_TYPE, "*/*")) })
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
                shown.forEach { action ->
                    val open = expanded == action.id
                    Row(verticalAlignment = Alignment.CenterVertically) {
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
                        IconButton(onClick = { update(AutoActions.without(actions, action.id)) }) {
                            Icon(InkloomIcons.Trash, tr("Delete", "删除"), Modifier.size(18.dp))
                        }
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

/** An action's steps: each with its on/off box; a tap picks the step Play starts at. */
@Composable
private fun AutoActionSteps(action: AutoAction, settings: AppSettings, selected: Int?, onSelect: (Int) -> Unit, onAction: (AutoAction) -> Unit,
    onToggle: (Int) -> Unit, onAdd: () -> Unit) {
    val language = LocalUiLanguage.current
    Column(Modifier.padding(start = 28.dp)) {
        action.steps.forEachIndexed { index, id ->
            val spec = CommandCatalog.find(id, settings.autoActions)
            val on = index !in action.skipped
            val tint = if (spec != null && on) Ink else MutedInk
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (selected == index) SageContainer else Color.Transparent).clickable { onSelect(index) },
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onToggle(index) }, Modifier.size(32.dp)) {
                    Icon(if (on) InkloomIcons.CheckBox else InkloomIcons.Square, if (on) tr("On", "开") else tr("Off", "关"), Modifier.size(16.dp), tint = tint)
                }
                Icon(spec?.let { commandIcon(it) } ?: InkloomIcons.Alert, null, Modifier.size(16.dp), tint = tint)
                Text(spec?.let { commandLabel(it, settings, language) } ?: id, Modifier.weight(1f).padding(start = 8.dp), fontSize = 13.sp, color = tint, maxLines = 1)
                IconButton(onClick = { onAction(AutoActions.withoutStep(action, index)) }, Modifier.size(32.dp)) {
                    Icon(InkloomIcons.Close, tr("Remove", "移除"), Modifier.size(16.dp))
                }
            }
        }
        IconButton(onClick = onAdd) { Icon(InkloomIcons.Plus, tr("Add step", "添加步骤"), Modifier.size(18.dp)) }
    }
}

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
