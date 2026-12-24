package app.inkloom.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.EditorPanel
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

internal fun editorPanelTitle(panel: EditorPanel, language: UiLanguage): String = language.text(
    when (panel) {
        EditorPanel.PAGES -> "Pages"; EditorPanel.BRUSHES -> "Brushes"; EditorPanel.LAYERS -> "Layers"
        EditorPanel.SUBTOOLS -> "Sub tools"; EditorPanel.PROPERTIES -> "Tool property"; EditorPanel.NAVIGATOR -> "Navigator"; EditorPanel.SUBVIEW -> "Sub view"; EditorPanel.MATERIALS -> "Materials"
        EditorPanel.BRUSH_DETAIL -> "Brush detail"; EditorPanel.HISTORY -> "History"
        EditorPanel.QUICK_ACCESS -> "Quick access"; EditorPanel.INFORMATION -> "Information"; EditorPanel.ALIGN -> "Align/Distribute"
        EditorPanel.TIMELINE -> "Timeline"; EditorPanel.ANIMATION_CELS -> "Animation cels"; EditorPanel.AUTO_ACTIONS -> "Auto action"
        EditorPanel.BRUSH_SIZE -> "Brush Size"; EditorPanel.COMMAND_BAR -> "Command Bar"; EditorPanel.VIEW_BAR -> "View Bar"; EditorPanel.TOOLBOX -> "Toolbox"; EditorPanel.GREY_VIEW -> "Greyscale window"
        EditorPanel.WHEEL -> "Wheel"; EditorPanel.PALETTES -> "Palettes"
        EditorPanel.MIX -> "Mix"; EditorPanel.NEARBY -> "Nearby"; EditorPanel.SLIDERS -> "Sliders"
        EditorPanel.INTERMEDIATE_BAR -> "Intermediate bar"; EditorPanel.SCRATCH -> "Color scratch pad"
    },
    when (panel) {
        EditorPanel.PAGES -> "页面"; EditorPanel.BRUSHES -> "笔刷"; EditorPanel.LAYERS -> "图层"
        EditorPanel.SUBTOOLS -> "子工具"; EditorPanel.PROPERTIES -> "工具属性"; EditorPanel.NAVIGATOR -> "导航器"; EditorPanel.SUBVIEW -> "子视图"; EditorPanel.MATERIALS -> "素材"
        EditorPanel.BRUSH_DETAIL -> "笔刷详细"; EditorPanel.HISTORY -> "历史记录"
        EditorPanel.QUICK_ACCESS -> "快速访问"; EditorPanel.INFORMATION -> "信息"; EditorPanel.ALIGN -> "对齐/均分"
        EditorPanel.TIMELINE -> "时间轴"; EditorPanel.ANIMATION_CELS -> "动画赛璐"; EditorPanel.AUTO_ACTIONS -> "自动动作"
        EditorPanel.BRUSH_SIZE -> "笔刷尺寸"; EditorPanel.COMMAND_BAR -> "命令栏"; EditorPanel.VIEW_BAR -> "视图栏"; EditorPanel.TOOLBOX -> "工具箱"; EditorPanel.GREY_VIEW -> "灰度小窗"
        EditorPanel.WHEEL -> "色环"; EditorPanel.PALETTES -> "色板"
        EditorPanel.MIX -> "混色"; EditorPanel.NEARBY -> "近似色"; EditorPanel.SLIDERS -> "滑块"
        EditorPanel.INTERMEDIATE_BAR -> "中间色条"; EditorPanel.SCRATCH -> "颜色草稿"
    },
)

internal fun editorPanelIcon(panel: EditorPanel): ImageVector = when (panel) {
    EditorPanel.PAGES -> InkloomIcons.Pages
    EditorPanel.BRUSHES -> InkloomIcons.Brushes
    EditorPanel.LAYERS -> InkloomIcons.Layers
    EditorPanel.SUBTOOLS -> InkloomIcons.Subtools
    EditorPanel.PROPERTIES -> InkloomIcons.Properties
    EditorPanel.NAVIGATOR -> InkloomIcons.Navigator
    EditorPanel.SUBVIEW -> InkloomIcons.Subview
    EditorPanel.GREY_VIEW -> InkloomIcons.Grey
    EditorPanel.MATERIALS -> InkloomIcons.Tile
    EditorPanel.BRUSH_DETAIL -> InkloomIcons.Wrench
    EditorPanel.HISTORY -> InkloomIcons.History
    EditorPanel.QUICK_ACCESS -> InkloomIcons.Star
    EditorPanel.INFORMATION -> InkloomIcons.Info
    EditorPanel.ALIGN -> InkloomIcons.Align
    EditorPanel.TIMELINE -> InkloomIcons.Timeline
    EditorPanel.ANIMATION_CELS -> InkloomIcons.Bulb
    EditorPanel.AUTO_ACTIONS -> InkloomIcons.Actions
    EditorPanel.BRUSH_SIZE -> InkloomIcons.Circle
    EditorPanel.COMMAND_BAR -> InkloomIcons.More
    EditorPanel.VIEW_BAR -> InkloomIcons.Rotate
    EditorPanel.TOOLBOX -> InkloomIcons.Grid
    EditorPanel.WHEEL -> InkloomIcons.Wheel
    EditorPanel.PALETTES -> InkloomIcons.Colors
    EditorPanel.MIX -> InkloomIcons.Mix
    EditorPanel.NEARBY -> InkloomIcons.Nearby
    EditorPanel.SLIDERS -> InkloomIcons.Sliders
    EditorPanel.INTERMEDIATE_BAR -> InkloomIcons.Gradient
    EditorPanel.SCRATCH -> InkloomIcons.Note
}

/** A bar of the editor (tool rail, tool options, panel rail) as one row of the Views list. */
internal data class ViewBar(val name: String, val icon: ImageVector, val shown: Boolean, val onToggle: (Boolean) -> Unit)

/**
 * A persistent window list: closing a panel never removes its slot from the saved layout.
 * Show all / hide all act on every view at once (Window › Hide all palettes, Krita's Show Dockers).
 */
@Composable
internal fun EditorViewManagerDialog(
    openPanels: Set<EditorPanel>,
    bars: List<ViewBar>,
    onToggle: (EditorPanel, Boolean) -> Unit,
    onSetAll: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val language = LocalUiLanguage.current
    fun tr(en: String, zh: String) = language.text(en, zh)
    StudioDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 400.dp),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Views", "视图"), Modifier.weight(1f))
                ViewsAllButton(InkloomIcons.Eye, tr("Show all views", "全部显示"),
                    enabled = openPanels.size < EditorPanel.entries.size || bars.any { !it.shown }) { onSetAll(true) }
                ViewsAllButton(InkloomIcons.EyeOff, tr("Hide all views", "全部隐藏"),
                    enabled = openPanels.isNotEmpty() || bars.any { it.shown }) { onSetAll(false) }
            }
        },
        text = {
            // Tall enough on a tablet for every view at once; shorter windows scroll.
            Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState())) {
                @Composable fun row(name: String, icon: ImageVector, shown: Boolean, onClick: () -> Unit) = Row(
                    Modifier.fillMaxWidth()
                        .semantics { contentDescription = tr(if (shown) "Hide $name view" else "Show $name view", if (shown) "隐藏${name}视图" else "显示${name}视图") }
                        .clickable(onClick = onClick)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(name, Modifier.weight(1f), fontSize = 13.sp)
                    if (shown) Icon(InkloomIcons.Check, tr("Shown", "已显示"), Modifier.size(17.dp))
                }
                Text(tr("Bars", "工具栏"), Modifier.padding(start = 12.dp, top = 3.dp, bottom = 3.dp), color = MutedInk, fontSize = 11.sp)
                bars.forEach { bar -> row(bar.name, bar.icon, bar.shown) { bar.onToggle(!bar.shown) } }
                HorizontalDivider(Modifier.padding(vertical = 7.dp), color = OutlineSoft)
                listOf(
                    tr("Notebook", "笔记") to listOf(EditorPanel.PAGES, EditorPanel.NAVIGATOR, EditorPanel.SUBVIEW, EditorPanel.GREY_VIEW, EditorPanel.MATERIALS, EditorPanel.HISTORY, EditorPanel.QUICK_ACCESS, EditorPanel.COMMAND_BAR, EditorPanel.VIEW_BAR, EditorPanel.INFORMATION),
                    tr("Painting", "绘画") to listOf(EditorPanel.TOOLBOX, EditorPanel.BRUSHES, EditorPanel.LAYERS, EditorPanel.SUBTOOLS, EditorPanel.PROPERTIES, EditorPanel.BRUSH_DETAIL, EditorPanel.ALIGN, EditorPanel.BRUSH_SIZE),
                    tr("Animation", "动画") to listOf(EditorPanel.TIMELINE, EditorPanel.ANIMATION_CELS, EditorPanel.AUTO_ACTIONS),
                    tr("Colors", "颜色") to listOf(EditorPanel.WHEEL, EditorPanel.PALETTES, EditorPanel.MIX, EditorPanel.NEARBY, EditorPanel.SLIDERS, EditorPanel.INTERMEDIATE_BAR, EditorPanel.SCRATCH),
                ).forEachIndexed { index, (group, panels) ->
                    if (index > 0) HorizontalDivider(Modifier.padding(vertical = 7.dp), color = OutlineSoft)
                    Text(group, Modifier.padding(start = 12.dp, top = 3.dp, bottom = 3.dp), color = MutedInk, fontSize = 11.sp)
                    panels.forEach { panel ->
                        val shown = panel in openPanels
                        row(editorPanelTitle(panel, language), editorPanelIcon(panel), shown) { onToggle(panel, !shown) }
                        // Window > Material [category] items open the Material palette at that category.
                        if (panel == EditorPanel.MATERIALS) app.inkloom.document.MaterialCategory.entries.forEach { category ->
                            Text(tr(category.path, category.zh), Modifier.fillMaxWidth().clickable {
                                MaterialPaletteFocus.requested = category; if (!shown) onToggle(panel, true)
                            }.padding(start = 42.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), fontSize = 13.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Done", "完成")) } },
    )
}

@Composable
private fun ViewsAllButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    HoverTooltip(description) {
        IconButton(onClick, Modifier.size(36.dp).semantics { contentDescription = description }, enabled = enabled) {
            Icon(icon, null, Modifier.size(19.dp), tint = if (enabled) LocalContentColor.current else MutedInk.copy(alpha = .4f))
        }
    }
}
