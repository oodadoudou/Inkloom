package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Says that a notebook's file could not be read, and offers not to say so again. */
@Composable
internal fun UnreadableNotebookDialog(onDismiss: (mute: Boolean) -> Unit) {
    var mute by remember { mutableStateOf(false) }
    StudioDialog(onDismissRequest = { onDismiss(mute) },
        title = { Text(tr("A notebook could not be read", "有笔记无法读取")) },
        text = {
            Column {
                Text(tr("Its file is kept unchanged. A newer Inkloom may open it.", "其文件保持原样，较新版本的 Inkloom 或可打开。"))
                StudioCheckRow(tr("Don't remind me again", "以后不再提醒"), mute, Modifier.padding(top = 8.dp)) { mute = it }
            }
        },
        confirmButton = { TextButton(onClick = { onDismiss(mute) }) { Text(tr("OK", "确定")) } })
}
