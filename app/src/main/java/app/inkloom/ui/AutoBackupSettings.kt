package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.AutoBackupEntry
import app.inkloom.document.AutoBackupService
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import java.text.DateFormat
import java.util.Date

/** Settings rows for automatic backup: on or off, how often, how many kept, and the restore list. */
internal fun LazyListScope.autoBackupItems(settings: AppSettings, onChange: (AppSettings) -> Unit, onOpenBackups: () -> Unit) {
    item { Text(settings.language.text("AUTOMATIC BACKUP", "自动备份"), color = MutedInk, fontSize = 12.sp) }
    item { SettingSwitch(settings.language.text("Back up changed files", "自动备份已更改的文件"), settings.autoBackup) { onChange(settings.copy(autoBackup = it)) } }
    if (settings.autoBackup) {
        item {
            val intervals = AutoBackupService.INTERVALS
            StudioSegmented(intervals.map { settings.language.text("$it min", "$it 分钟") }, intervals.indexOf(settings.autoBackupMinutes),
                { onChange(settings.copy(autoBackupMinutes = intervals[it])) }, label = settings.language.text("Every", "间隔"))
        }
        item {
            val generations = AutoBackupService.GENERATIONS
            StudioSegmented(generations.map(Int::toString), generations.indexOf(settings.autoBackupKeep),
                { onChange(settings.copy(autoBackupKeep = generations[it])) }, label = settings.language.text("Keep", "保留"))
        }
    }
    item {
        OutlinedButton(onClick = onOpenBackups, modifier = Modifier.fillMaxWidth()) {
            Icon(InkloomIcons.History, null); Spacer(Modifier.width(8.dp)); Text(settings.language.text("Automatic backups", "自动备份"))
        }
    }
}

/** Every automatic backup, newest first; each restores as a new file or can be deleted. */
@Composable
internal fun AutoBackupsDialog(entries: List<AutoBackupEntry>, language: UiLanguage, onRestore: (AutoBackupEntry) -> Unit,
                               onDelete: (AutoBackupEntry) -> Unit, onDismiss: () -> Unit) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(language.text("Automatic backups", "自动备份")) }, text = {
        if (entries.isEmpty()) Text(language.text("No backups yet", "暂无备份"), color = MutedInk)
        else LazyColumn(Modifier.dialogContentWidth(280.dp, 480.dp).heightIn(max = 480.dp).semantics { contentDescription = "Automatic backups" },
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(entries, key = { it.file.path }) { entry ->
                AutoBackupRow(entry, formatter.format(Date(entry.createdAt)), language, { onRestore(entry) }, { onDelete(entry) })
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(language.text("Done", "完成")) } })
}

@Composable
private fun AutoBackupRow(entry: AutoBackupEntry, date: String, language: UiLanguage, onRestore: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(entry.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(date, style = MaterialTheme.typography.bodySmall, color = MutedInk)
        }
        IconButton(onRestore, Modifier.size(40.dp)) { Icon(InkloomIcons.History, language.text("Restore ${entry.title} from $date", "恢复 $date 的 ${entry.title}")) }
        IconButton(onDelete, Modifier.size(40.dp)) { Icon(InkloomIcons.Trash, language.text("Delete backup of ${entry.title} from $date", "删除 $date 的 ${entry.title} 备份")) }
    }
}
