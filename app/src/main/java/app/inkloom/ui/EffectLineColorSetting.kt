package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.inkloom.settings.EffectLineColor
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text

/**
 * CSP's Line color / Fill color menu: Main color, Sub color, User color, and Select user color, which
 * opens the colour picker and makes the picked colour the user colour.
 */
internal fun effectLineColorSetting(id: String, label: String, type: EffectLineColor, user: Long, language: UiLanguage,
                                    set: (EffectLineColor, Long) -> Unit): ToolSetting = ToolSetting(id, label) { modifier ->
    var picking by remember { mutableStateOf(false) }
    val types = EffectLineColor.entries
    val options = listOf(language.text("Main color", "主色"), language.text("Sub color", "辅色"), language.text("User color", "用户色"),
        language.text("Select user color…", "选择用户色…"))
    PropertyChoice(label, options, types.indexOf(type), { i -> if (i == types.size) picking = true else set(types[i], user) }, modifier)
    if (picking) StandardColorPickerDialog(user.toInt(), language,
        onConfirm = { set(EffectLineColor.USER, (it.toLong() and 0xFFFFFFL) or 0xFF000000L); picking = false }, onDismiss = { picking = false })
}
