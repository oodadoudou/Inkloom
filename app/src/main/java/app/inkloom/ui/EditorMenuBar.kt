package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BuiltInWorkspace
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.EditorMenu
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.MenuEntry
import app.inkloom.settings.MenuHostAction
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Chrome
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** What the menu bar's items act on; the editor fills it in. */
internal class EditorMenuHost(
    val registry: () -> CommandRegistry,
    val panelShown: (EditorPanel) -> Boolean,
    val togglePanel: (EditorPanel) -> Unit,
    val applyWorkspace: (BuiltInWorkspace) -> Unit,
    val layoutLocked: () -> Boolean,
    val run: (MenuHostAction) -> Unit,
)

/** The names the workspace menus give the built-in layouts. */
internal fun builtInWorkspaceName(workspace: BuiltInWorkspace, language: UiLanguage): String = when (workspace) {
    BuiltInWorkspace.STUDIO -> language.text("Rails layout", "Rails 布局")
    BuiltInWorkspace.TWO_COLUMN -> language.text("Two-column layout", "双栏布局")
    BuiltInWorkspace.PHOTOSHOP -> language.text("Photoshop layout", "Photoshop 布局")
    BuiltInWorkspace.PROCREATE -> language.text("Procreate layout", "Procreate 布局")
    BuiltInWorkspace.PAINTING -> language.text("Painting workspace", "绘画面板工作区")
    BuiltInWorkspace.READING -> language.text("Reading workspace", "阅读工作区")
}

/**
 * A compact menu bar along the top of the editor: one row of menu titles, each opening its list.
 * Rows are pen-sized; a command that cannot run now is greyed out, an option that is on is ticked.
 */
@Composable
internal fun EditorMenuBar(menus: List<EditorMenu>, host: EditorMenuHost, settings: AppSettings, language: UiLanguage, leading: @Composable () -> Unit = {}) {
    var open by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.fillMaxWidth().height(PanelMetrics.MenuBarHeight).background(Chrome), verticalAlignment = Alignment.CenterVertically) {
        leading()
        Row(Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically) {
            menus.forEachIndexed { index, menu ->
                val title = language.text(menu.english, menu.chinese)
                Box {
                    Box(Modifier.fillMaxHeight().widthIn(min = 44.dp).background(if (open == index) SageContainer else Color.Transparent)
                        .clickable { open = index }.semantics { contentDescription = "Menu ${menu.english}" }.padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center) {
                        Text(title, fontSize = 12.sp, color = Ink, maxLines = 1)
                    }
                    DropdownMenu(open == index, { open = null }, Modifier.heightIn(max = 560.dp)) {
                        MenuEntries(menu.entries, host, settings, language) { open = null }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuEntries(entries: List<MenuEntry>, host: EditorMenuHost, settings: AppSettings, language: UiLanguage, close: () -> Unit) {
    val registry = host.registry()
    entries.forEachIndexed { index, entry ->
        when (entry) {
            MenuEntry.Separator -> if (index > 0 && index < entries.lastIndex) HorizontalDivider(color = OutlineSoft)
            is MenuEntry.Command -> {
                val spec = CommandCatalog.find(entry.id, settings.autoActions) ?: return@forEachIndexed
                val command = registry[entry.id]
                MenuRow(commandLabel(spec, settings, language), checked = command?.selected?.invoke() == true,
                    enabled = command?.enabled?.invoke() == true) { close(); registry.run(entry.id) }
            }
            is MenuEntry.Panel -> MenuRow(editorPanelTitle(entry.panel, language), checked = host.panelShown(entry.panel)) {
                close(); host.togglePanel(entry.panel)
            }
            is MenuEntry.Workspace -> MenuRow(builtInWorkspaceName(entry.workspace, language)) { close(); host.applyWorkspace(entry.workspace) }
            is MenuEntry.Host -> MenuRow(language.text(entry.action.english, entry.action.chinese),
                checked = entry.action == MenuHostAction.LOCK_LAYOUT && host.layoutLocked()) { close(); host.run(entry.action) }
        }
    }
}

@Composable
private fun MenuRow(label: String, checked: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    StudioMenuItem(text = { Text(label, fontSize = 13.sp, maxLines = 1) }, onClick = onClick, enabled = enabled,
        leadingIcon = { if (checked) Icon(InkloomIcons.Check, null) })
}
