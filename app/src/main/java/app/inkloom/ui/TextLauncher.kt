package app.inkloom.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import app.inkloom.model.EditorTool
import app.inkloom.settings.AppSettings
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.settings.viewSnapSettings
import app.inkloom.ui.theme.OutlineSoft

/** The text being typed with its own undo and redo, as the Text launcher's buttons step through it. */
internal class TextEditHistory(first: TextFieldValue) {
    private val back = mutableStateListOf<TextFieldValue>()
    private val ahead = mutableStateListOf<TextFieldValue>()
    var value by mutableStateOf(first)
        private set

    val canUndo: Boolean get() = back.isNotEmpty()
    val canRedo: Boolean get() = ahead.isNotEmpty()

    fun edit(next: TextFieldValue) {
        // An input method's word in progress is one step: only the text before it began is kept, without its composition.
        if (next.text != value.text && value.composition == null) { back += value; ahead.clear() }
        value = next
    }

    fun undo() { back.removeLastOrNull()?.let { ahead += value; value = it } }
    fun redo() { ahead.removeLastOrNull()?.let { back += value; value = it } }

    /** The selection replaced by [inserted], as Paste does. */
    fun replaceSelection(inserted: String) {
        val range = value.selection
        val text = value.text.replaceRange(range.min, range.max, inserted)
        edit(TextFieldValue(text, TextRange(range.min + inserted.length)))
    }
}

/**
 * The insert text dialog's body: the text with CSP's Text launcher under it (View > Text launcher)
 * and the Text tool's settings, which the launcher's Sub Tool Detail button shows and hides.
 */
@Composable
internal fun TextInsertBody(text: String, onText: (String) -> Unit, settings: AppSettings, onSettingsChange: (AppSettings) -> Unit,
                            showSettings: Boolean, onOk: () -> Unit, onCancel: () -> Unit) {
    val language = settings.language
    val history = remember { TextEditHistory(TextFieldValue(text, TextRange(text.length))) }
    var detail by rememberSaveable { mutableStateOf(true) }
    fun edit(next: TextFieldValue) { history.edit(next); if (next.text != text) onText(next.text) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StudioOutlinedTextField(history.value, ::edit, minLines = 3, label = { Text(language.text("Text", "文本")) })
        if (settings.viewSnapSettings.textLauncher) TextLauncher(history, language, showSettings, detail, { detail = it },
            { onText(history.value.text) }, onOk, onCancel)
        if (showSettings && detail) {
            val rows = textToolSettings(ToolSettingsInput(settings, onSettingsChange))
            ToolSettingsColumn(rows, settings.toolPropertyPins.pinned(EditorTool.TEXT, rows.map(ToolSetting::id)),
                onPinned = { id, on -> onSettingsChange(settings.copy(toolPropertyPins = settings.toolPropertyPins.toggled(EditorTool.TEXT, id, on))) })
        }
    }
}

/** CSP's Text launcher on Android: Undo, Redo, Cut, Copy, Paste, Sub Tool Detail, OK and Cancel. */
@Composable
private fun TextLauncher(history: TextEditHistory, language: UiLanguage, hasDetail: Boolean, detail: Boolean, onDetail: (Boolean) -> Unit,
                         onChanged: () -> Unit, onOk: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager }
    val value = history.value
    val selected = value.text.substring(value.selection.min, value.selection.max)
    fun copy() { clipboard?.setPrimaryClip(ClipData.newPlainText("text", selected)) }
    Row(Modifier.fillMaxWidth().border(1.dp, OutlineSoft, RoundedCornerShape(10.dp)).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        LauncherButton(InkloomIcons.Undo, language.text("Undo", "撤销"), history.canUndo) { history.undo(); onChanged() }
        LauncherButton(InkloomIcons.Redo, language.text("Redo", "重做"), history.canRedo) { history.redo(); onChanged() }
        LauncherButton(InkloomIcons.Cut, language.text("Cut", "剪切"), selected.isNotEmpty()) { copy(); history.replaceSelection(""); onChanged() }
        LauncherButton(InkloomIcons.Copy, language.text("Copy", "复制"), selected.isNotEmpty()) { copy() }
        LauncherButton(InkloomIcons.Paste, language.text("Paste", "粘贴"), clipboard?.hasPrimaryClip() == true) {
            clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.let { history.replaceSelection(it); onChanged() }
        }
        if (hasDetail) LauncherButton(InkloomIcons.Sliders, language.text("Sub Tool Detail", "辅助工具详细"), true, selected = detail) { onDetail(!detail) }
        LauncherButton(InkloomIcons.Check, language.text("OK", "确定"), true, onClick = onOk)
        LauncherButton(InkloomIcons.Close, language.text("Cancel", "取消"), true, onClick = onCancel)
    }
}

@Composable
private fun LauncherButton(icon: ImageVector, label: String, enabled: Boolean, selected: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(40.dp), enabled = enabled) {
        Icon(icon, label, Modifier.size(20.dp), tint = if (selected) androidx.compose.material3.MaterialTheme.colorScheme.primary
            else androidx.compose.material3.LocalContentColor.current)
    }
}
