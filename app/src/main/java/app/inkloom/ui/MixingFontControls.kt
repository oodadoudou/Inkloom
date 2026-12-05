package app.inkloom.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.document.MixingCharacterType
import app.inkloom.document.MixingFont
import app.inkloom.document.MixingFontPart
import app.inkloom.settings.TextToolMore
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import kotlin.math.roundToInt

/** CSP's Mixing font row of the Text tool: the font new text is entered in, with New, Change and Delete. */
internal fun mixingFontSetting(m: TextToolMore, defaultFont: String?, language: UiLanguage, more: (TextToolMore) -> Unit): ToolSetting =
    ToolSetting("text.mixingFont", language.text("Mixing font", "混合字体"), pinnable = false) { modifier ->
        var editing by remember { mutableStateOf<MixingFont?>(null) }
        var creating by remember { mutableStateOf(false) }
        val names = m.mixingFonts.map { it.name }
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f)) {
                PropertyChoice(language.text("Mixing font", "混合字体"), listOf(language.text("None", "无")) + names,
                    m.activeMixingFont?.let { names.indexOf(it.name) + 1 } ?: 0, { more(m.copy(mixingFont = names.getOrNull(it - 1))) })
            }
            IconButton({ creating = true }, Modifier.size(32.dp)) { Icon(InkloomIcons.Plus, language.text("New", "新建"), Modifier.size(18.dp)) }
            val active = m.activeMixingFont
            IconButton({ editing = active }, Modifier.size(32.dp), enabled = active != null) { Icon(InkloomIcons.Pencil, language.text("Change", "更改"), Modifier.size(18.dp)) }
            IconButton({ active?.let { a -> more(m.copy(mixingFonts = m.mixingFonts.filter { it.name != a.name }, mixingFont = null)) } }, Modifier.size(32.dp),
                enabled = active != null) { Icon(InkloomIcons.Trash, language.text("Delete", "删除"), Modifier.size(18.dp)) }
        }
        if (creating) MixingFontDialog(MixingFont("", defaultFont), true, names, language, { creating = false }) { made ->
            more(m.copy(mixingFonts = m.mixingFonts + made, mixingFont = made.name)); creating = false
        }
        editing?.let { start ->
            MixingFontDialog(start, false, names, language, { editing = null }) { changed ->
                more(m.copy(mixingFonts = m.mixingFonts.map { if (it.name == start.name) changed else it })); editing = null
            }
        }
    }

/** CSP's Create mixing font dialog: name, default font, and per character type a checkbox, font and letter size. */
@Composable
private fun MixingFontDialog(start: MixingFont, naming: Boolean, taken: List<String>, language: UiLanguage, onDismiss: () -> Unit, onSave: (MixingFont) -> Unit) {
    fun tr(en: String, zh: String) = language.text(en, zh)
    var draft by remember(start) { mutableStateOf(start) }
    val nameOk = !naming || (draft.name.isNotBlank() && draft.name.trim() !in taken)
    StudioDialog(onDismissRequest = onDismiss, title = { Text(tr("Mixing font", "混合字体")) },
        confirmButton = { StudioButton(tr("OK", "确定"), { onSave(draft.copy(name = draft.name.trim())) }, enabled = nameOk) },
        dismissButton = { StudioButton(tr("Cancel", "取消"), onDismiss) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (naming) StudioOutlinedTextField(draft.name, { draft = draft.copy(name = it) }, Modifier.fillMaxWidth(),
                    label = { Text(tr("Name", "名称")) }, singleLine = true)
                Text(tr("Default", "默认"))
                TextFontField(draft.defaultFont, language) { draft = draft.copy(defaultFont = it) }
                MixingCharacterType.entries.forEach { type ->
                    val part = draft.parts.firstOrNull { it.type == type } ?: MixingFontPart(type)
                    fun set(next: MixingFontPart) { draft = draft.copy(parts = MixingCharacterType.entries.map { t -> if (t == type) next else draft.parts.firstOrNull { it.type == t } ?: MixingFontPart(t) }) }
                    StudioCheckRow(typeLabel(type, language), part.enabled, { set(part.copy(enabled = it)) })
                    if (part.enabled) {
                        TextFontField(part.font ?: draft.defaultFont, language) { set(part.copy(font = it)) }
                        StudioSliderRow(tr("Letter size", "文字大小"), part.sizePercent, MixingFontPart.SIZE_RANGE, { set(part.copy(sizePercent = it.roundToInt().toFloat())) },
                            unit = "%", decimals = 0)
                    }
                }
            }
        })
}

private fun typeLabel(type: MixingCharacterType, language: UiLanguage): String = when (type) {
    MixingCharacterType.KANJI -> language.text("Kanji", "汉字")
    MixingCharacterType.HIRAGANA -> language.text("Hiragana", "平假名")
    MixingCharacterType.KATAKANA -> language.text("Katakana", "片假名")
    MixingCharacterType.FULL_WIDTH_ALPHANUMERIC -> language.text("Full-width alphanumeric", "全角英数字")
    MixingCharacterType.HALF_WIDTH_ALPHANUMERIC -> language.text("Half-width alphanumeric", "半角英数字")
    MixingCharacterType.SYMBOL -> language.text("Symbols", "符号")
}
