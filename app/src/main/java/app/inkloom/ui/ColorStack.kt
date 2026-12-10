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
 * The wheel's own switch, then one small switch per palette in [BuiltInWorkspaces.STACKED_COLOR_PANELS]: on puts
 * it under the wheel, off takes it away. Several can be on at once, each in its own part of the column. The
 * wheel's switch folds the wheel away, so the palettes under it get its height.
 */
@Composable
internal fun ColorStackToggles(open: Set<EditorPanel>, wheelShown: Boolean, onWheel: (Boolean) -> Unit, onToggle: (EditorPanel, Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(PanelMetrics.ColorToggleRowHeight).padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        // Each switch is its full width while the row has room, and they share the row evenly when it has not.
        val share = Modifier.weight(1f, fill = false)
        ColorStackToggle(EditorPanel.WHEEL, wheelShown, share, onWheel)
        BuiltInWorkspaces.STACKED_COLOR_PANELS.forEach { panel -> ColorStackToggle(panel, panel in open, share) { onToggle(panel, it) } }
    }
}

@Composable
private fun ColorStackToggle(panel: EditorPanel, on: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    val language = LocalUiLanguage.current
    val shape = RoundedCornerShape(4.dp)
    Box(modifier.size(PanelMetrics.ColorToggleWidth, PanelMetrics.ColorToggleHeight).clip(shape).background(if (on) SageContainer else Color.Transparent)
        .toggleable(on, role = Role.Switch, onValueChange = onChange)
        .semantics { contentDescription = editorPanelTitle(panel, language) }, contentAlignment = Alignment.Center) {
        Icon(editorPanelIcon(panel), null, Modifier.size(15.dp), tint = if (on) Ink else MutedInk)
    }
}
