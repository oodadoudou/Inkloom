package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.document.InkTextAlignment
import app.inkloom.settings.TextToolSettings
import app.inkloom.settings.ToolPropertyPins as Ids
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer
import kotlin.math.roundToInt

/** The Text tool's settings, as CSP's: font, size, style, alignment, direction, edge. */
internal fun textToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val text = input.settings.textTool
    val language = input.language
    fun change(next: TextToolSettings) = input.change { copy(textTool = next.normalized()) }
    val alignments = InkTextAlignment.entries
    return listOf(
        ToolSetting(Ids.TEXT_FONT, language.text("Font", "字体")) { modifier ->
            Box(modifier.fillMaxWidth()) { TextFontField(text.font, language) { change(text.copy(font = it)) } }
        },
        barSetting(Ids.TEXT_SIZE, language.text("Size", "大小"), ToolSettingValue(text.size, TextToolSettings.sizeRange,
            { pageUnitLabel(it) }, { change(text.copy(size = it)) },
            { ValueBarMath.sqrtFraction(it, TextToolSettings.sizeRange) }, { ValueBarMath.sqrtValue(it, TextToolSettings.sizeRange) })),
        ToolSetting(Ids.TEXT_STYLE, language.text("Style", "样式")) { modifier ->
            Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StyleToggle("B", language.text("Bold", "粗体"), text.bold, Modifier.weight(1f), weight = FontWeight.Bold) { change(text.copy(bold = it)) }
                StyleToggle("I", language.text("Italic", "斜体"), text.italic, Modifier.weight(1f), style = FontStyle.Italic) { change(text.copy(italic = it)) }
                StyleToggle("U", language.text("Underline", "下划线"), text.underline, Modifier.weight(1f), decoration = TextDecoration.Underline) {
                    change(text.copy(underline = it))
                }
            }
        },
        choiceSetting(Ids.TEXT_ALIGNMENT, language.text("Alignment", "对齐"), alignments.map { alignmentLabel(it, language) },
            alignments.indexOf(text.alignment)) { change(text.copy(alignment = alignments[it])) },
        choiceSetting(Ids.TEXT_DIRECTION, language.text("Direction", "方向"),
            listOf(language.text("Horizontal", "横排"), language.text("Vertical", "竖排")), if (text.vertical) 1 else 0) {
            change(text.copy(vertical = it == 1))
        },
        barSetting("text.edge", language.text("Edge", "描边"), ToolSettingValue(text.edge, TextToolSettings.edgeRange,
            { if (it <= 0f) language.text("Off", "关") else pageUnitLabel(it) }, { change(text.copy(edge = (it * 2f).roundToInt() / 2f)) })),
    )
}

private fun alignmentLabel(alignment: InkTextAlignment, language: UiLanguage): String = when (alignment) {
    InkTextAlignment.START -> language.text("Left", "左")
    InkTextAlignment.CENTER -> language.text("Center", "居中")
    InkTextAlignment.END -> language.text("Right", "右")
}

@androidx.compose.runtime.Composable
private fun StyleToggle(glyph: String, label: String, on: Boolean, modifier: Modifier, weight: FontWeight = FontWeight.Normal,
                        style: FontStyle = FontStyle.Normal, decoration: TextDecoration? = null, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.height(32.dp).clip(shape).background(if (on) SageContainer else Field)
        .border(1.dp, if (on) Ink.copy(alpha = .35f) else OutlineSoft, shape)
        .toggleable(value = on, role = Role.Checkbox, onValueChange = onChange)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Text(glyph, color = if (on) Ink else MutedInk, fontSize = 14.sp, fontWeight = weight, fontStyle = style, textDecoration = decoration)
    }
}
