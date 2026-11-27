package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.SageContainer

/**
 * What the Studio palette can do with its brush; a null action is not offered for this brush.
 * Edits save as they are made, so there is no Save or Cancel: Reset and version history undo them.
 */
internal class BrushStudioActions(
    val onReset: (() -> Unit)? = null,
    val onDuplicate: (() -> Unit)? = null,
    val onSaveAsInitial: (() -> Unit)? = null,
    val onHistory: (() -> Unit)? = null,
    val onDelete: (() -> Unit)? = null,
)

private val IconShape = RoundedCornerShape(8.dp)

/** The brush's name, then Reset, Duplicate, the drawing pad switch and the rest in "…". */
@Composable
internal fun BrushStudioHeader(
    name: String,
    language: UiLanguage,
    actions: BrushStudioActions,
    padShown: Boolean,
    onPadShown: (Boolean) -> Unit,
) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    Row(
        Modifier.fillMaxWidth().height(40.dp).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(name, Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        HeaderIcon(InkloomIcons.Reset, tr("Reset", "重置"), enabled = actions.onReset != null) { actions.onReset?.invoke() }
        actions.onDuplicate?.let { HeaderIcon(InkloomIcons.Copy, tr("Duplicate", "复制"), onClick = it) }
        PadToggle(tr("Drawing pad", "试笔板"), padShown, onPadShown)
        MoreMenu(language, actions)
    }
}

@Composable
private fun MoreMenu(language: UiLanguage, actions: BrushStudioActions) {
    val items = listOfNotNull(
        actions.onSaveAsInitial?.let { language.text("Save as initial", "设为初始设置") to it },
        actions.onHistory?.let { language.text("Version history", "版本历史") to it },
    )
    if (items.isEmpty() && actions.onDelete == null) return
    var open by remember { mutableStateOf(false) }
    Box {
        HeaderIcon(InkloomIcons.More, language.text("More", "更多")) { open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            items.forEach { (label, action) ->
                StudioMenuItem(text = { Text(label) }, onClick = { open = false; action() })
            }
            actions.onDelete?.let { delete ->
                StudioMenuItem(text = { Text(language.text("Delete", "删除"), color = MaterialTheme.colorScheme.error) },
                    onClick = { open = false; delete() })
            }
        }
    }
}

@Composable
private fun PadToggle(description: String, shown: Boolean, onShown: (Boolean) -> Unit) {
    Box(
        Modifier.size(36.dp).padding(2.dp).clip(IconShape)
            .background(if (shown) SageContainer else Color.Transparent)
            .toggleable(value = shown, role = Role.Switch, onValueChange = onShown)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(InkloomIcons.Gesture, null, Modifier.size(18.dp), tint = Ink)
    }
}

@Composable
private fun HeaderIcon(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(36.dp).padding(2.dp).clip(IconShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .alpha(if (enabled) 1f else .38f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(18.dp), tint = Ink)
    }
}
