package app.inkloom.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.settings.AlignCommandCatalog
import app.inkloom.settings.AlignPalette
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.alignPalette
import app.inkloom.settings.text
import app.inkloom.settings.withAlignPalette
import java.io.File

/** What Edit > Align/Distribute runs on: the palette's settings and the host the palette is given. */
internal class AlignCommandHandlers(
    val settings: () -> AppSettings,
    val onSettingsChange: (AppSettings) -> Unit,
    val host: () -> AlignDistributeHost,
    val fontsRoot: File,
)

/** CSP's Edit > Align/Distribute as bindable commands, running the Align/Distribute palette's code. */
internal fun alignCommands(h: AlignCommandHandlers?): List<EditorCommand> = AlignCommandCatalog.commands.map { spec ->
    val operation = AlignCommandCatalog.operation(spec.id)
    val reference = AlignCommandCatalog.reference(spec.id)
    fun change(update: (AlignPalette) -> AlignPalette) { h?.let { it.onSettingsChange(it.settings().withAlignPalette(update)) } }
    fun palette() = h?.settings()?.alignPalette
    when {
        operation != null -> EditorCommand(spec.id, enabled = { h != null }) {
            h?.let { alignDistribute(operation, it.settings().alignPalette, it.host(), it.fontsRoot) }
        }
        reference != null -> EditorCommand(spec.id, enabled = { h != null }, selected = { palette()?.reference == reference }) {
            change { it.copy(reference = reference) }
        }
        spec.id == AlignCommandCatalog.TEXT_BOUNDS -> EditorCommand(spec.id, enabled = { h != null }, selected = { palette()?.textBounds == true }) {
            change { it.copy(textBounds = !it.textBounds) }
        }
        else -> EditorCommand(spec.id, enabled = { h != null }, selected = { palette()?.vectorCenter == true }) {
            change { it.copy(vectorCenter = !it.vectorCenter) }
        }
    }
}

/** Edit > Align/Distribute in the editor's menu: one entry that opens CSP's submenu in place. */
@Composable
internal fun AlignDistributeMenuItems(registry: CommandRegistry, language: UiLanguage, close: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    StudioMenuItem(text = { Text(language.text("Align/Distribute", "对齐・均分")) }, leadingIcon = { Icon(InkloomIcons.AlignLeft, null) },
        trailingIcon = { Icon(if (open) InkloomIcons.ChevronUp else InkloomIcons.ChevronDown, null) }, onClick = { open = !open })
    if (!open) return
    AlignCommandCatalog.commands.forEach { spec ->
        val on = registry[spec.id]?.selected?.invoke() == true
        StudioMenuItem(text = { Text(language.text(spec.english, spec.chinese)) }, modifier = Modifier.padding(start = 16.dp),
            trailingIcon = { if (on) Icon(InkloomIcons.Check, null, Modifier.size(20.dp)) },
            enabled = registry.isEnabled(spec.id), onClick = { close(); registry.run(spec.id) })
    }
}
