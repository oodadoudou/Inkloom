package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import app.inkloom.ui.theme.Paper

/** What the Studio header can do; a null action is not offered for this brush. */
internal class BrushStudioActions(
    val onReset: (() -> Unit)?,
    val onDuplicate: () -> Unit,
    val onSaveAs: () -> Unit,
    val onDelete: (() -> Unit)?,
    val onCancel: () -> Unit,
    val onDone: () -> Unit,
)

/** The brush's name and the Studio's actions as icons. */
@Composable
internal fun BrushStudioHeader(name: String, language: UiLanguage, actions: BrushStudioActions) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    Row(
        Modifier.fillMaxWidth().height(52.dp).padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(name, Modifier.weight(1f), color = Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        HeaderIcon(InkloomIcons.Reset, tr("Reset", "重置"), enabled = actions.onReset != null) { actions.onReset?.invoke() }
        HeaderIcon(InkloomIcons.Copy, tr("Duplicate", "复制"), onClick = actions.onDuplicate)
        MoreMenu(language, actions)
        Spacer(Modifier.width(4.dp))
        HeaderIcon(InkloomIcons.Close, tr("Cancel", "取消"), onClick = actions.onCancel)
        HeaderIcon(InkloomIcons.Check, tr("Done", "完成"), filled = true, onClick = actions.onDone)
    }
}

@Composable
private fun MoreMenu(language: UiLanguage, actions: BrushStudioActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        HeaderIcon(InkloomIcons.More, language.text("More", "更多")) { open = true }
        DropdownMenu(open, { open = false }, shape = RoundedCornerShape(10.dp)) {
            StudioMenuItem(text = { Text(language.text("Save As", "另存为")) }, onClick = { open = false; actions.onSaveAs() })
            actions.onDelete?.let { delete ->
                StudioMenuItem(text = { Text(language.text("Delete", "删除"), color = MaterialTheme.colorScheme.error) },
                    onClick = { open = false; delete() })
            }
        }
    }
}

@Composable
private fun HeaderIcon(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    filled: Boolean = false,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier.size(40.dp).padding(2.dp).clip(shape)
            .background(if (filled) Ink else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .alpha(if (enabled) 1f else .38f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (filled) Paper else Ink)
    }
}
