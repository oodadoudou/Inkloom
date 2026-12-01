package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.InkDocument
import app.inkloom.document.TimelapsePlans
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * CSP's timelapse: recording on or off for this file, the recorded frame count, and an MP4 export
 * of a chosen length. The recording can be deleted here; it also goes when the file is deleted.
 */
@Composable
internal fun TimelapseDialog(document: InkDocument, frameCount: Int, language: UiLanguage, onRecording: (Boolean) -> Unit,
                             onExport: (app.inkloom.document.TimelapseExportOptions) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    val lengths = TimelapsePlans.LENGTHS
    var length by remember { mutableIntStateOf(lengths.lastIndex) }
    val sides = app.inkloom.document.TimelapseExportOptions.LONG_SIDES
    var side by remember { mutableIntStateOf(sides.lastIndex) }
    val aspects = app.inkloom.document.TimelapseAspect.entries
    var aspect by remember { mutableIntStateOf(0) }
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Timelapse", "延时录像")) }, text = {
        Column(Modifier.dialogContentWidth(260.dp, 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingSwitch(tr("Record", "录制"), document.timelapse, onRecording)
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Frames", "帧数"), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                Text("$frameCount", style = MaterialTheme.typography.bodyMedium)
                IconButton(onDelete, Modifier.size(40.dp), enabled = frameCount > 0) {
                    Icon(InkloomIcons.Trash, tr("Delete recording", "删除录像"))
                }
            }
            StudioSegmented(lengths.map { seconds -> seconds?.let { "$it s" } ?: tr("All", "全部") }, length, { length = it },
                label = tr("Length", "时长"))
            StudioSegmented(sides.map { "$it" }, side, { side = it }, label = tr("Long side (px)", "长边 (px)"))
            StudioSegmented(listOf(tr("Canvas", "画布"), "16:9", "9:16", "4:3", "1:1"), aspect, { aspect = it }, label = tr("Aspect ratio", "宽高比"))
        }
    }, confirmButton = {
        TextButton({ onExport(app.inkloom.document.TimelapseExportOptions(lengths[length], sides[side], aspects[aspect])) }, enabled = frameCount > 0) { Text(tr("Export MP4", "导出 MP4")) }
    }, dismissButton = { TextButton(onDismiss) { Text(tr("Done", "完成")) } })
}
