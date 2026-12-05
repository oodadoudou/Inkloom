package app.inkloom.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.settings.CanvasPreferences
import app.inkloom.settings.CommandCatalog
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer

/**
 * CSP's Command Bar: one row of command buttons. A tap runs one; a long press moves it or deletes
 * it; the last button adds a command.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CommandBarPanel() {
    val bridge = LocalEditorBridge.current ?: return
    val host = bridge.commandHost ?: return
    val settings = bridge.appSettings
    val language = LocalUiLanguage.current
    val items = LocalCanvasPreferences.current.commandBar
    fun change(next: List<String>) = bridge.changeSettings { s ->
        s.copy(canvasPreferences = CanvasPreferences.decode(s.canvasPreferences).copy(commandBar = next).encode())
    }
    var picking by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEachIndexed { index, id ->
            val spec = CommandCatalog.find(id, settings.autoActions) ?: return@forEachIndexed
            val command = host.registry[id]
            val enabled = command?.enabled?.invoke() == true
            var menu by remember(id) { mutableStateOf(false) }
            Box {
                Box(Modifier.size(TILE).clip(RoundedCornerShape(8.dp)).background(if (command?.selected?.invoke() == true) SageContainer else Color.Transparent)
                    .combinedClickable(onLongClick = { menu = true }) { if (enabled) host.registry.run(id) }
                    .semantics { contentDescription = commandLabel(spec, settings, language) }, contentAlignment = Alignment.Center) {
                    Icon(commandIcon(spec, command?.swapped?.invoke() == true), null, Modifier.size(19.dp), tint = if (enabled) Ink else MutedInk)
                }
                DropdownMenu(menu, { menu = false }) {
                    if (index > 0) StudioMenuItem(text = { Text(tr("Move left", "左移")) }, leadingIcon = { Icon(InkloomIcons.ChevronLeft, null) },
                        onClick = { menu = false; change(moved(items, index, -1)) })
                    if (index < items.lastIndex) StudioMenuItem(text = { Text(tr("Move right", "右移")) }, leadingIcon = { Icon(InkloomIcons.ChevronRight, null) },
                        onClick = { menu = false; change(moved(items, index, 1)) })
                    StudioMenuItem(text = { Text(tr("Delete", "删除")) }, leadingIcon = { Icon(InkloomIcons.Trash, null) },
                        onClick = { menu = false; change(items.filterIndexed { i, _ -> i != index }) })
                }
            }
        }
        val addLabel = tr("Add", "添加")
        Box(Modifier.size(TILE).clip(RoundedCornerShape(8.dp)).combinedClickable { picking = true }.semantics { contentDescription = addLabel },
            contentAlignment = Alignment.Center) { Icon(InkloomIcons.Plus, null, Modifier.size(18.dp), tint = MutedInk) }
    }
    if (picking) CommandPickerDialog(settings, exclude = items.toSet() + CommandCatalog.AUTO_ACTIONS, onPick = { id ->
        picking = false
        id?.let { change(items + it) }
    }, onDismiss = { picking = false })
}

private val TILE = 38.dp

private fun moved(items: List<String>, index: Int, by: Int): List<String> =
    items.toMutableList().apply { add(index + by, removeAt(index)) }
