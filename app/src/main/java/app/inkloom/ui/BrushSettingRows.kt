package app.inkloom.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.PressureCurveShape
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import java.util.Locale

/** One brush setting as the control its kind calls for: a switch, a choice or a value bar. */
@Composable
internal fun BrushSettingRow(
    option: BrushOptionDescriptor,
    value: Float,
    language: UiLanguage,
    onValue: (Float) -> Unit,
    onFinished: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = brushSettingLabel(option, language)
    when {
        option.id.endsWith("Enabled") -> PropertySwitch(label, value >= .5f, { onValue(if (it) 1f else 0f); onFinished() }, modifier)
        option.id.endsWith("CurveShape") -> {
            val current = PressureCurveShape.entries.getOrElse(value.toInt()) { PressureCurveShape.LINEAR }
            val shapes = PressureCurveShape.entries.filter { it != PressureCurveShape.CUSTOM || it == current }
            PropertyChoice(label, shapes.map { it.localizedLabel(language) }, shapes.indexOf(current),
                { onValue(shapes[it].ordinal.toFloat()); onFinished() }, modifier)
        }
        else -> PropertyBar(label, value, option.valueRange, onValue, onFinished, brushSettingFormat(option),
            modifier = modifier, onCancel = onCancel)
    }
}

/** A setting with its eye in front: the eye pins it to Tool Settings or takes it off. */
@Composable
internal fun PinnableBrushSettingRow(
    option: BrushOptionDescriptor,
    pinned: Boolean,
    onPinned: (Boolean) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val name = brushSettingLabel(option, LocalUiLanguage.current)
    val description = if (pinned) tr("Hide $name from tool settings", "从工具属性中隐藏$name")
        else tr("Show $name in tool settings", "在工具属性中显示$name")
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onPinned(!pinned) }, Modifier.size(28.dp).semantics { selected = pinned }) {
            Icon(if (pinned) InkloomIcons.Eye else InkloomIcons.EyeOff, description, Modifier.size(16.dp),
                tint = if (pinned) Ink else MutedInk)
        }
        Spacer(Modifier.width(4.dp))
        content(Modifier.weight(1f))
    }
}

internal fun brushSettingFormat(option: BrushOptionDescriptor): (Float) -> String {
    val range = option.valueRange
    return when {
        option.id.endsWith("rotation", ignoreCase = true) -> { value -> String.format(Locale.ROOT, "%.0f°", value) }
        range.start >= 0f && range.endInclusive <= 1f -> { value -> String.format(Locale.ROOT, "%.0f%%", value * 100f) }
        range.endInclusive - range.start > 10f -> { value -> String.format(Locale.ROOT, "%.0f", value) }
        else -> { value -> String.format(Locale.ROOT, "%.2f", value) }
    }
}

internal fun brushSettingLabel(option: BrushOptionDescriptor, language: UiLanguage): String = when (option.id) {
    "flow" -> language.text("Flow", "流量")
    "pressureSizeEnabled" -> language.text("Pressure controls size", "笔压控制尺寸")
    "smoothing" -> language.text("Stabilization", "防抖")
    "rotation" -> language.text("Direction", "方向")
    "hardness" -> language.text("Hardness", "硬度")
    "paperGrainDensity" -> language.text("Paper density", "纸纹浓度")
    else -> runCatching { option.localizedLabel(language) }.getOrDefault(option.label)
}
