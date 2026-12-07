package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.settings.BuiltInWorkspaces
import app.inkloom.settings.EditorPanel
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.SageContainer

/**
 * One small switch per palette in [BuiltInWorkspaces.STACKED_COLOR_PANELS]: on puts it under the wheel, off takes it
 * away. Several can be on at once, each in its own part of the column.
 */
@Composable
internal fun ColorStackToggles(open: Set<EditorPanel>, onToggle: (EditorPanel, Boolean) -> Unit) {
    val language = LocalUiLanguage.current
    Row(Modifier.fillMaxWidth().height(PanelMetrics.ColorToggleRowHeight).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BuiltInWorkspaces.STACKED_COLOR_PANELS.forEach { panel ->
            val on = panel in open
            val shape = RoundedCornerShape(4.dp)
            Box(Modifier.size(PanelMetrics.ColorToggleWidth, PanelMetrics.ColorToggleHeight).clip(shape).background(if (on) SageContainer else Color.Transparent)
                .toggleable(on, role = Role.Switch) { onToggle(panel, it) }
                .semantics { contentDescription = editorPanelTitle(panel, language) }, contentAlignment = Alignment.Center) {
                Icon(editorPanelIcon(panel), null, Modifier.size(15.dp), tint = if (on) Ink else MutedInk)
            }
        }
    }
}
