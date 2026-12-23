package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkloom.document.UnreadableNotebook
import app.inkloom.document.UnreadableReason
import app.inkloom.ui.theme.MutedInk
import java.text.DateFormat
import java.util.Date

/**
 * The notebooks whose files could not be read: which they are and why, each to export or to delete.
 * As the notice at start ([offerMute]) it can also be told not to come back.
 */
@Composable
internal fun UnreadableNotebooksDialog(notebooks: List<UnreadableNotebook>, offerMute: Boolean, onExport: (UnreadableNotebook) -> Unit,
                                       onDelete: (UnreadableNotebook) -> Unit, onDismiss: (mute: Boolean) -> Unit) {
    var mute by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<UnreadableNotebook?>(null) }
    StudioDialog(onDismissRequest = { onDismiss(mute) },
        title = { Text(tr("Some notebooks could not be read", "有笔记无法读取")) },
        text = {
            Column {
                Text(tr("Their files are kept unchanged. A newer Inkloom may open them. Until they open or are deleted, deleting other notebooks frees little space.",
                    "其文件保持原样，较新版本的 Inkloom 或可打开。在它们能打开或被删除之前，删除其他笔记只能腾出很少的空间。"))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(notebooks, key = { it.id }) { UnreadableRow(it, { onExport(it) }, { deleting = it }) }
                }
                if (offerMute) StudioCheckRow(tr("Don't remind me again", "以后不再提醒"), mute, Modifier.padding(top = 8.dp)) { mute = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(mute) }) { Text(tr("OK", "确定")) } })
    deleting?.let { notebook ->
        StudioDialog(onDismissRequest = { deleting = null },
            title = { Text(tr("Delete “${notebook.name()}” permanently?", "彻底删除「${notebook.name()}」？")) },
            text = { Text(tr("This cannot be undone. To keep a copy, export it first.", "删除后无法恢复。想留一份的话，请先导出。")) },
            confirmButton = { TextButton(onClick = { deleting = null; onDelete(notebook) }) { Text(tr("Delete", "删除"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel", "取消")) } })
    }
}

@Composable
private fun UnreadableNotebook.name() = title ?: tr("Unknown title", "标题未知")

@Composable
private fun UnreadableRow(notebook: UnreadableNotebook, onExport: () -> Unit, onDelete: () -> Unit) {
    val formatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    val reason = when (notebook.reason) {
        UnreadableReason.NEWER_VERSION -> tr("Made by a newer Inkloom", "由更新版本的 Inkloom 创建")
        UnreadableReason.OLD_VERSION -> tr("Made by an early Inkloom that is no longer supported", "由已不支持的早期 Inkloom 创建")
        UnreadableReason.DAMAGED -> tr("Damaged, or in a format this version cannot read", "文件已损坏，或格式与当前版本不兼容")
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(notebook.name(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${formatter.format(Date(notebook.modifiedAt))} · ${fileSize(notebook.bytes)}", style = MaterialTheme.typography.bodySmall, color = MutedInk)
            Text(reason, style = MaterialTheme.typography.bodySmall, color = MutedInk)
            // The other two reasons already say it all; this tells what is wrong with the file.
            if (notebook.reason == UnreadableReason.DAMAGED) Text(notebook.detail, style = MaterialTheme.typography.bodySmall, color = MutedInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        BarIcon(InkloomIcons.Upload, tr("Export", "导出"), 44.dp, MaterialTheme.colorScheme.onSurface, onClick = onExport)
        BarIcon(InkloomIcons.Trash, tr("Delete permanently", "彻底删除"), 44.dp, MaterialTheme.colorScheme.error, onClick = onDelete)
    }
}
