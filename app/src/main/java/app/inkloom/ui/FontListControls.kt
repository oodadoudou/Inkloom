package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.FontList

/** CSP's font list choice at the top of the font menu: All, then each list; the plus makes a new list. */
@Composable
internal fun FontListTabs(lists: List<FontList>, shown: String?, onShow: (String?) -> Unit, onCreate: (String) -> Unit) {
    var naming by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SetTabs(listOf(tr("All", "全部")) + lists.map { it.name }, lists.indexOfFirst { it.name == shown } + 1,
            { index -> onShow(lists.getOrNull(index - 1)?.name) }, Modifier.weight(1f))
        IconButton({ naming = true }, Modifier.size(36.dp)) { Icon(InkloomIcons.Plus, tr("New font list", "新建字体列表"), Modifier.size(18.dp)) }
    }
    if (naming) {
        var name by remember { mutableStateOf("") }
        StudioDialog(onDismissRequest = { naming = false }, title = { Text(tr("New font list", "新建字体列表")) }, text = {
            StudioOutlinedTextField(name, { name = it.take(40) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Name", "名称")) })
        }, confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { naming = false; onCreate(name.trim()) }) { Text(tr("OK", "确定")) } },
            dismissButton = { TextButton({ naming = false }) { Text(tr("Cancel", "取消")) } })
    }
}

/** Ticks which fonts are in the list [list]; [fonts] are (entry, name) pairs. */
@Composable
internal fun FontListEditDialog(list: FontList, fonts: List<Pair<String, String>>, onDone: (List<String>?) -> Unit) {
    var chosen by remember(list) { mutableStateOf(list.entries.toSet()) }
    StudioDialog(onDismissRequest = { onDone(null) }, title = { Text(list.name) }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            fonts.forEach { (entry, name) -> StudioCheckRow(name, entry in chosen, { on -> chosen = if (on) chosen + entry else chosen - entry }) }
        }
    }, confirmButton = { TextButton({ onDone(fonts.map { it.first }.filter { it in chosen }) }) { Text(tr("OK", "确定")) } },
        dismissButton = { TextButton({ onDone(null) }) { Text(tr("Cancel", "取消")) } })
}
