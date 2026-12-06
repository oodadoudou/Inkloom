package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.CommandShortcuts
import app.inkloom.settings.DefaultShortcutResolver
import app.inkloom.settings.ShortcutCategory
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk

/** Every command that has a keyboard shortcut, with it, by category; the search narrows the list. */
internal fun shortcutList(settings: AppSettings, search: String = ""): List<Pair<ShortcutCategory, List<Pair<String, String>>>> {
    val commands = CommandCatalog.all(settings.autoActions)
    return ShortcutCategory.entries.mapNotNull { category ->
        val rows = commands.filter { it.category == category }.mapNotNull { spec ->
            val keys = CommandShortcuts.bindingsFor(settings.shortcutBindings, spec.id).joinToString("  ") { DefaultShortcutResolver.display(it.chord) }
            val name = commandLabel(spec, settings, settings.language)
            (name to keys).takeIf { keys.isNotBlank() && (search.isBlank() || name.contains(search.trim(), true) || keys.contains(search.trim(), true)) }
        }
        rows.takeIf { it.isNotEmpty() }?.let { category to it }
    }
}

/** Help > Shortcut list: the keyboard shortcuts in use, read-only. */
@Composable
internal fun ShortcutListDialog(settings: AppSettings, onDismiss: () -> Unit) {
    val language = settings.language
    var search by remember { mutableStateOf("") }
    val groups = shortcutList(settings, search)
    StudioDialog(onDismissRequest = onDismiss, title = { Text(language.text("Shortcut list", "快捷键列表")) }, text = {
        Column(Modifier.widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StudioOutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(language.text("Search", "搜索")) })
            LazyColumn(Modifier.heightIn(max = 460.dp)) {
                groups.forEach { (category, rows) ->
                    item { Text(shortcutCategoryLabel(category, language).uppercase(), Modifier.padding(top = 8.dp), color = MutedInk, fontSize = 11.sp) }
                    rows.forEach { (name, keys) ->
                        item { Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Text(name, Modifier.weight(1f), fontSize = 13.sp)
                            Text(keys, color = MutedInk, fontSize = 13.sp)
                        } }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onDismiss) { Text(language.text("Close", "关闭")) } })
}

/** Reset all settings: every setting back to how Inkloom starts; files, brushes and materials stay. */
@Composable
internal fun ResetAllSettingsDialog(settings: AppSettings, onChange: (AppSettings) -> Unit, onDismiss: () -> Unit) {
    val language = settings.language
    StudioDialog(onDismissRequest = onDismiss, title = { Text(language.text("Reset all settings", "重置所有设置")) },
        text = { Text(language.text("Every setting goes back to how Inkloom starts. Files, brushes and materials stay.",
            "所有设置恢复为初始状态。文件、笔刷与素材不受影响。")) },
        confirmButton = { TextButton({ onChange(AppSettings(language = settings.language)); onDismiss() }) { Text(language.text("Reset", "重置")) } },
        dismissButton = { TextButton(onDismiss) { Text(language.text("Cancel", "取消")) } })
}
