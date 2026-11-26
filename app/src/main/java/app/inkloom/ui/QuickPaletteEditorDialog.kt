package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.QuickPaletteCommands
import app.inkloom.ui.theme.MutedInk

/** The radial quick palette's eight slots, clockwise from the top; tap one to choose its command. */
@Composable
internal fun QuickPaletteEditorDialog(settings: AppSettings, onChange: (AppSettings) -> Unit, onDismiss: () -> Unit) {
    val language = LocalUiLanguage.current
    var editing by remember { mutableStateOf<Int?>(null) }
    val slots = QuickPaletteCommands.normalize(settings.quickPaletteCommands)
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Quick palette", "快捷轮盘")) },
        dismissButton = {
            IconButton(onClick = { onChange(settings.copy(quickPaletteCommands = QuickPaletteCommands.DEFAULT)) }) {
                Icon(InkloomIcons.Reset, tr("Reset", "重置"))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } },
        text = {
            Column(Modifier.fillMaxWidth()) {
                slots.forEachIndexed { index, id ->
                    val spec = id.takeIf(String::isNotEmpty)?.let { CommandCatalog.find(it, settings.autoActions) }
                    StudioMenuItem(
                        text = { if (spec != null) Text(commandLabel(spec, settings, language)) else Text(tr("None", "无"), color = MutedInk) },
                        leadingIcon = { Icon(spec?.let { commandIcon(it) } ?: InkloomIcons.Dot, null, Modifier.size(18.dp)) },
                        trailingIcon = { Icon(InkloomIcons.ChevronRight, null, Modifier.size(16.dp)) },
                        onClick = { editing = index },
                    )
                }
            }
        },
    )
    editing?.let { index ->
        CommandPickerDialog(settings, allowNone = true,
            onPick = { id -> onChange(settings.copy(quickPaletteCommands = QuickPaletteCommands.withSlot(slots, index, id))); editing = null },
            onDismiss = { editing = null })
    }
}
