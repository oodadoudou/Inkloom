package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.AutoAction
import app.inkloom.settings.AutoActions
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.text
import app.inkloom.ui.theme.Accent
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import java.util.UUID

/**
 * The editor's auto actions: the dialog from the Actions menu, and while recording, a small badge
 * with the step count and a stop button. A stopped recording becomes a new auto action.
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
                        AutoAction(UUID.randomUUID().toString(), AutoActions.nextName(settings.autoActions, language.text("Auto action", "自动动作")), recorded))))
                    host.autoActionsOpen = true
                }) { Icon(InkloomIcons.Square, tr("Stop recording", "停止录制"), Modifier.size(18.dp)) }
            }
        }
    }
    if (host.autoActionsOpen) AutoActionsDialog(
        settings = settings,
        onActions = { onSettingsChange(settings.copy(autoActions = AutoActions.normalize(it))) },
        onPlay = { id -> host.autoActionsOpen = false; host.play(id) },
        onRecord = { host.autoActionsOpen = false; host.startRecording() },
        onDismiss = { host.autoActionsOpen = false },
    )
}

@Composable
private fun AutoActionsDialog(settings: AppSettings, onActions: (List<AutoAction>) -> Unit, onPlay: (String) -> Unit,
    onRecord: () -> Unit, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    val actions = settings.autoActions
    var expanded by remember { mutableStateOf<String?>(null) }
    var addingTo by remember { mutableStateOf<String?>(null) }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Auto actions", "自动动作")) },
        dismissButton = {
            Row {
                IconButton(onClick = {
                    val id = UUID.randomUUID().toString()
                    onActions(actions + AutoAction(id, AutoActions.nextName(actions, language.text("Auto action", "自动动作"))))
                    expanded = id
                }) { Icon(InkloomIcons.Plus, tr("New auto action", "新建自动动作")) }
                IconButton(onClick = onRecord) { Icon(InkloomIcons.Dot, tr("Record", "录制"), tint = Accent) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                actions.forEach { action ->
                    val open = expanded == action.id
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { expanded = if (open) null else action.id }) {
                            Icon(if (open) InkloomIcons.ChevronUp else InkloomIcons.ChevronDown, tr("Steps", "步骤"), Modifier.size(18.dp))
                        }
                        StudioOutlinedTextField(action.name, { name -> onActions(actions.map { if (it.id == action.id) it.copy(name = name.take(AutoActions.MAX_NAME_LENGTH)) else it }) },
                            Modifier.weight(1f), singleLine = true)
                        IconButton(onClick = { onPlay(action.id) }, enabled = action.steps.isNotEmpty()) {
                            Icon(InkloomIcons.Triangle, tr("Play", "播放"), Modifier.size(18.dp).rotate(90f))
                        }
                        IconButton(onClick = { onActions(AutoActions.without(actions, action.id)) }) {
                            Icon(InkloomIcons.Trash, tr("Delete", "删除"), Modifier.size(18.dp))
                        }
                    }
                    if (open) AutoActionSteps(action, settings,
                        onSteps = { steps -> onActions(actions.map { if (it.id == action.id) it.copy(steps = steps) else it }) },
                        onAdd = { addingTo = action.id })
                    HorizontalDivider(color = OutlineSoft)
                }
            }
        },
    )
    addingTo?.let { target ->
        CommandPickerDialog(settings, exclude = setOf(CommandCatalog.AUTO_ACTIONS, CommandCatalog.autoActionCommandId(target)),
            onPick = { id ->
                if (id != null) onActions(actions.map { if (it.id == target) it.copy(steps = (it.steps + id).take(AutoActions.MAX_STEPS)) else it })
                addingTo = null
            },
            onDismiss = { addingTo = null })
    }
}

@Composable
private fun AutoActionSteps(action: AutoAction, settings: AppSettings, onSteps: (List<String>) -> Unit, onAdd: () -> Unit) {
    val language = LocalUiLanguage.current
    Column(Modifier.padding(start = 40.dp)) {
        action.steps.forEachIndexed { index, id ->
            val spec = CommandCatalog.find(id, settings.autoActions)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(spec?.let { commandIcon(it) } ?: InkloomIcons.Alert, null, Modifier.size(16.dp), tint = if (spec != null) Ink else MutedInk)
                Text(spec?.let { commandLabel(it, settings, language) } ?: id, Modifier.weight(1f).padding(start = 8.dp), fontSize = 13.sp,
                    color = if (spec != null) Ink else MutedInk, maxLines = 1)
                IconButton(onClick = { onSteps(action.steps.filterIndexed { step, _ -> step != index }) }) {
                    Icon(InkloomIcons.Close, tr("Remove", "移除"), Modifier.size(16.dp))
                }
            }
        }
        IconButton(onClick = onAdd) { Icon(InkloomIcons.Plus, tr("Add step", "添加步骤"), Modifier.size(18.dp)) }
    }
}
