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
import app.inkloom.settings.TextAddMode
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

/**
 * The Text tool's settings, as CSP's: font, size, style, alignment, direction, edge, line space,
 * character spacing, ratios, background, TateChuYoko and How to add. A change also reaches the
 * selected text, as CSP's Tool property does.
 */
internal fun textToolSettings(input: ToolSettingsInput): List<ToolSetting> {
    val text = input.settings.textTool
    val language = input.language
    fun change(next: TextToolSettings) {
        if (next.more.applyTo == app.inkloom.settings.TextApplyTo.SELECTED)
            input.selectedText?.let { selected -> next.changes(text, selected, input.expression).takeIf { it != selected }?.let(input.onSelectedText) }
        input.change { copy(textTool = next.normalized()) }
    }
    val alignments = InkTextAlignment.entries
    return baseRows(input, text, language, alignments, ::change) + typographyRows(text, language, ::change) + textToolDetailRows(text, language, ::change) + circleRows(text, language, ::change)
}

/** CSP's Circular arrangement: radius, direction and even spacing, for the Circular text sub tool. */
private fun circleRows(text: TextToolSettings, language: UiLanguage, change: (TextToolSettings) -> Unit): List<ToolSetting> {
    val circle = text.circle ?: return emptyList()
    fun set(next: app.inkloom.document.TextCircle) = change(text.copy(circle = next.normalized()))
    return listOf(
        barSetting("text.circleRadius", language.text("Radius", "圆的半径"), ToolSettingValue(circle.radius, 1f..1000f,
            { pageUnitLabel(it) }, { set(circle.copy(radius = it.roundToInt().toFloat())) })),
        choiceSetting("text.circleDirection", language.text("Direction", "配置方向"),
            listOf(language.text("Clockwise", "顺时针"), language.text("Counterclockwise", "逆时针")), if (circle.clockwise) 0 else 1) {
            set(circle.copy(clockwise = it == 0))
        },
        switchSetting("text.circleEven", language.text("Even spacing", "均匀配置"), circle.even) { set(circle.copy(even = it)) },
    )
}

private fun baseRows(input: ToolSettingsInput, text: TextToolSettings, language: UiLanguage, alignments: List<InkTextAlignment>,
                     change: (TextToolSettings) -> Unit): List<ToolSetting> {
    return listOf(
        ToolSetting(Ids.TEXT_FONT, language.text("Font", "字体")) { modifier ->
            Box(modifier.fillMaxWidth()) { TextFontField(text.font, language) { change(text.copy(font = it)) } }
        },
        barSetting(Ids.TEXT_SIZE, language.text("Size", "大小"), ToolSettingValue(text.size, TextToolSettings.sizeRange,
            DisplayUnits::textSize, { change(text.copy(size = it)) },
            { ValueBarMath.sqrtFraction(it, TextToolSettings.sizeRange) }, { ValueBarMath.sqrtValue(it, TextToolSettings.sizeRange) })),
        ToolSetting(Ids.TEXT_STYLE, language.text("Style", "样式")) { modifier ->
            Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StyleToggle("B", language.text("Bold", "粗体"), text.bold, Modifier.weight(1f), weight = FontWeight.Bold) { change(text.copy(bold = it)) }
                StyleToggle("I", language.text("Italic", "斜体"), text.italic, Modifier.weight(1f), style = FontStyle.Italic) { change(text.copy(italic = it)) }
                StyleToggle("U", language.text("Underline", "下划线"), text.underline, Modifier.weight(1f), decoration = TextDecoration.Underline) {
                    change(text.copy(underline = it))
                }
                StyleToggle("S", language.text("Strikethrough", "删除线"), text.look.strikethrough, Modifier.weight(1f), decoration = TextDecoration.LineThrough) {
                    change(text.copy(look = text.look.copy(strikethrough = it)))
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

private fun percent(value: Float): String = "${(value * 100f).roundToInt()}%"

private fun typographyRows(text: TextToolSettings, language: UiLanguage, change: (TextToolSettings) -> Unit): List<ToolSetting> {
    val modes = TextAddMode.entries
    val background = text.background
    val rows = mutableListOf<ToolSetting>()
    if (!text.more.lineSpaceByLength) rows += barSetting("text.lineSpace", language.text("Line space", "行距"), ToolSettingValue(text.lineSpacing, TextToolSettings.lineSpacingRange,
            ::percent, { change(text.copy(lineSpacing = (it * 100f).roundToInt() / 100f)) }))
    rows += listOf(
        barSetting("text.spacing", language.text("Spacing", "字距"), ToolSettingValue(text.letterSpacing, TextToolSettings.letterSpacingRange,
            ::percent, { change(text.copy(letterSpacing = (it * 100f).roundToInt() / 100f)) })),
        barSetting("text.hRatio", language.text("Width ratio", "水平比例"), ToolSettingValue(text.horizontalRatio, TextToolSettings.ratioRange,
            ::percent, { change(text.copy(horizontalRatio = (it * 100f).roundToInt() / 100f)) },
            { ValueBarMath.sqrtFraction(it, TextToolSettings.ratioRange) }, { ValueBarMath.sqrtValue(it, TextToolSettings.ratioRange) })),
        barSetting("text.vRatio", language.text("Height ratio", "垂直比例"), ToolSettingValue(text.verticalRatio, TextToolSettings.ratioRange,
            ::percent, { change(text.copy(verticalRatio = (it * 100f).roundToInt() / 100f)) },
            { ValueBarMath.sqrtFraction(it, TextToolSettings.ratioRange) }, { ValueBarMath.sqrtValue(it, TextToolSettings.ratioRange) })),
        ToolSetting("text.background", language.text("Background", "背景")) { modifier ->
            Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PropertySwitch(language.text("Background", "背景"), background != null,
                    { change(text.copy(background = if (it) BACKGROUND_DEFAULT else null)) }, Modifier.weight(1f))
                if (background != null) BrushColorPicker((background or 0xFF000000L).toInt(), onColor = { color ->
                    change(text.copy(background = (background and 0xFF000000L) or (color.toLong() and 0xFFFFFFL)))
                })
            }
        },
    )
    if (background != null) rows += barSetting("text.backgroundOpacity", language.text("Opacity", "不透明度"),
        ToolSettingValue(((background ushr 24) and 0xFF) / 255f, 0f..1f, ::percent, { alpha ->
            change(text.copy(background = ((alpha * 255f).roundToInt().coerceIn(0, 255).toLong() shl 24) or (background and 0xFFFFFFL)))
        }))
    rows += choiceSetting("text.tateChuYoko", language.text("TateChuYoko", "纵中横"),
        listOf(language.text("Off", "关")) + (1..TextToolSettings.MAX_TATE_CHU_YOKO).map(Int::toString), text.tateChuYoko) {
        change(text.copy(tateChuYoko = it))
    }
    rows += choiceSetting("text.howToAdd", language.text("Add to", "添加到"),
        listOf(language.text("New", "新建"), language.text("Selected", "所选"), language.text("Auto", "自动")), modes.indexOf(text.howToAdd)) {
        change(text.copy(howToAdd = modes[it]))
    }
    return rows
}

private const val BACKGROUND_DEFAULT = 0xFFFFFFFFL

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
