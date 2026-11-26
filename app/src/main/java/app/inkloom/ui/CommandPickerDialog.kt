package app.inkloom.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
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
import app.inkloom.settings.ShortcutCategory
import app.inkloom.ui.theme.MutedInk

/** Picks one registered command, grouped as in Shortcut Settings. Picking "None" passes null. */
@Composable
internal fun CommandPickerDialog(
    settings: AppSettings,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
    allowNone: Boolean = false,
    exclude: Set<String> = emptySet(),
) {
    val language = LocalUiLanguage.current
    var search by remember { mutableStateOf("") }
    val query = search.trim()
    val groups = ShortcutCategory.entries.mapNotNull { category ->
        CommandCatalog.all(settings.autoActions)
            .filter { it.category == category && it.id !in exclude }
            .map { it to commandLabel(it, settings, language) }
            .filter { (_, label) -> query.isEmpty() || label.contains(query, ignoreCase = true) }
            .takeIf { it.isNotEmpty() }?.let { category to it }
    }
    StudioDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Command", "命令")) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel", "取消")) } },
        text = {
            Column(Modifier.fillMaxWidth()) {
                StudioOutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
                    leadingIcon = { Icon(InkloomIcons.Search, tr("Search", "搜索")) })
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(top = 6.dp)) {
                    if (allowNone && query.isEmpty()) item("none") {
                        StudioMenuItem(text = { Text(tr("None", "无")) }, leadingIcon = { Icon(InkloomIcons.Close, null, Modifier.size(18.dp)) },
                            onClick = { onPick(null) })
                    }
                    groups.forEach { (category, commands) ->
                        item("category-${category.name}") {
                            Text(shortcutCategoryLabel(category, language).uppercase(), color = MutedInk, fontSize = 11.sp,
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp))
                        }
                        items(commands, key = { it.first.id }) { (spec, label) ->
                            StudioMenuItem(text = { Text(label) }, leadingIcon = { Icon(commandIcon(spec), null, Modifier.size(18.dp)) },
                                onClick = { onPick(spec.id) })
                        }
                    }
                }
            }
        },
    )
}
