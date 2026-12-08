package app.inkloom.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.DabTransferMode
import app.inkloom.brushpresetv5.DualCompositeMode
import app.inkloom.brushpresetv5.EditorCurves
import app.inkloom.brushpresetv5.PressureCurveShape
import app.inkloom.brushpresetv5.TipOrder
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

private val RowHeight: Dp
    @Composable @ReadOnlyComposable get() = PropertyRowHeight
private val ControlShape = RoundedCornerShape(8.dp)
private val PinWidth = 28.dp

/**
 * One Studio setting: the eye, then its control. [pinned] is whether the setting shows in Tool
 * Settings; null for settings that always show there, which get no eye. [onValue] follows a moving
 * finger; [onFinished] ends the gesture, at once for a switch, a choice or a curve shape.
 */
@Composable
internal fun BrushStudioOptionRow(
    option: BrushOptionDescriptor,
    preset: BrushPresetV5,
    language: UiLanguage,
    pinned: Boolean?,
    onPin: (Boolean) -> Unit,
    onValue: (BrushPresetV5) -> Unit,
    onFinished: () -> Unit,
) {
    val label = option.localizedLabel(language)
    fun set(next: BrushPresetV5) { onValue(next); onFinished() }
    StudioPinnedRow(label, pinned, onPin, language) {
        val current = option.get(preset)
        when (BrushStudioLayout.kind(option)) {
            BrushStudioRowKind.CHOICE -> {
                val labels = choiceLabels(option.id, language)
                PropertyChoice(label, labels, current.toInt().coerceIn(labels.indices), { set(option.apply(preset, it.toFloat())) })
            }
            BrushStudioRowKind.CURVE -> PressureCurveRow(option, preset, label, language, onValue, onFinished)
            BrushStudioRowKind.SWITCH -> PropertySwitch(label, current >= .5f, { set(option.apply(preset, if (it) 1f else 0f)) })
            BrushStudioRowKind.BAR -> PropertyBar(
                label, current, option.valueRange, { onValue(option.apply(preset, it)) }, onFinished = onFinished,
                format = { BrushStudioLayout.format(option, it) },
            )
        }
    }
}

/** The canvas size, always in Tool Settings, so it has no eye. */
@Composable
internal fun BrushStudioSizeRow(size: BrushStudioSize, value: Float, language: UiLanguage, onValue: (Float) -> Unit) {
    val range = size.range
    StudioPinnedRow(language.text("Size", "大小"), pinned = null, onPin = {}, language) {
        PropertyBar(
            language.text("Size", "大小"), value, range, { onValue(size.normalized(it)) }, onFinished = {},
            format = size::format,
            toFraction = if (size.pixels) ({ ValueBarMath.fraction(it, range) }) else ({ app.inkloom.document.BrushSizeLimits.fraction(it) }),
            fromFraction = if (size.pixels) ({ range.start + it * (range.endInclusive - range.start) }) else ({ app.inkloom.document.BrushSizeLimits.size(it) }),
        )
    }
}

@Composable
private fun StudioPinnedRow(
    label: String,
    pinned: Boolean?,
    onPin: (Boolean) -> Unit,
    language: UiLanguage,
    content: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(PinWidth).height(RowHeight), contentAlignment = Alignment.Center) {
            if (pinned != null) PinToggle(label, pinned, onPin, language)
        }
        Spacer(Modifier.width(4.dp))
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
private fun PinToggle(label: String, pinned: Boolean, onPin: (Boolean) -> Unit, language: UiLanguage) {
    val description = language.text("$label in Tool Settings", "$label 显示在工具属性")
    Box(
        Modifier.size(PinWidth).clip(ControlShape)
            .toggleable(value = pinned, role = Role.Checkbox, onValueChange = onPin)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (pinned) InkloomIcons.Eye else InkloomIcons.EyeOff, null, Modifier.size(18.dp),
            tint = if (pinned) Ink else MutedInk)
    }
}

/** A pressure curve: its name and three shape buttons drawn as the curves they set, then the editor. */
@Composable
private fun PressureCurveRow(
    option: BrushOptionDescriptor,
    preset: BrushPresetV5,
    label: String,
    language: UiLanguage,
    onValue: (BrushPresetV5) -> Unit,
    onFinished: () -> Unit,
) {
    val current = option.get(preset).toInt()
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().height(RowHeight), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, Modifier.weight(1f), color = Ink, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            PressureCurveShapes.forEach { shape ->
                CurveShapeButton(shape, shape.ordinal == current, shape.localizedLabel(language)) {
                    onValue(option.apply(preset, shape.ordinal.toFloat())); onFinished()
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        BrushPressureCurve(option.id, preset, language, onValue, onFinished)
    }
}

/** The shapes offered as buttons; a custom curve is made by dragging the editor. */
internal val PressureCurveShapes = PressureCurveShape.entries.filter { it != PressureCurveShape.CUSTOM }

@Composable
private fun CurveShapeButton(shape: PressureCurveShape, selected: Boolean, description: String, onClick: () -> Unit) {
    val points = EditorCurves.controlPoints(shape)
    Box(
        Modifier.size(28.dp).clip(ControlShape).background(if (selected) SageContainer else Field)
            .border(1.dp, OutlineSoft, ControlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(16.dp).padding(1.dp)) {
            val path = Path()
            val steps = 24
            for (i in 0..steps) {
                val x = i / steps.toFloat()
                val at = Offset(x * size.width, (1f - EditorCurves.evaluate(points, x)) * size.height)
                if (i == 0) path.moveTo(at.x, at.y) else path.lineTo(at.x, at.y)
            }
            drawPath(path, if (selected) Ink else MutedInk, style = Stroke(1.5.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

private fun choiceLabels(id: String, language: UiLanguage): List<String> = when (id) {
    "stampTransfer" -> DabTransferMode.entries.map { it.localizedLabel(language) }
    "tipOrder" -> TipOrder.entries.map { it.localizedLabel(language) }
    "blendMode" -> BrushBlendMode.entries.map { it.localizedLabel(language) }
    "textureMode" -> app.inkloom.brushpresetv5.BrushMaterialOptions.TEXTURE_MODES.map { textureModeLabel(it, language) }
    "smoothingSpeedMode" -> listOf(language.text("Increase stabilization when drawing slowly", "慢速描绘时增加防抖"),
        language.text("Reduce stabilization when drawing quickly", "快速描绘时减少防抖"))
    "taperMode" -> listOf(language.text("Length", "长度"), language.text("Percentage", "百分比"), language.text("Fade", "淡出"))
    "gapKind" -> listOf(language.text("Fixed", "固定"), language.text("Wide", "宽"), language.text("Normal", "普通"), language.text("Narrow", "窄"))
    "particleDirection" -> listOf(language.text("None", "无"), language.text("Direction of line", "线的方向"),
        language.text("Direction of whole spray", "喷洒整体方向"), language.text("Spray toward center", "朝向中心"), language.text("Random", "随机"))
    "tipFlipHorizontal", "tipFlipVertical" -> listOf(language.text("Off", "关"), language.text("Flip", "翻转"), language.text("Random", "随机"),
        language.text("Flip on reversed strokes", "反向笔画时翻转"))
    "colorJitterTarget" -> listOf(language.text("Main color and sub color", "主色和辅助色"), language.text("Main color", "主色"),
        language.text("Sub color", "辅助色"))
    "thicknessDirection" -> listOf(language.text("Horizontal", "水平"), language.text("Vertical", "垂直"))
    "colorMixMode" -> listOf(language.text("Blend", "混合"), language.text("Running color", "运色"), language.text("Smear", "涂抹"),
        language.text("Paint blend", "颜料混合"))
    "mixingMode" -> listOf(language.text("Standard", "标准"), language.text("Perceptual", "感知"))
    "paintMixMode" -> paintMixModeLabels(language)
    else -> DualCompositeMode.entries.map { it.localizedLabel(language) }
}

/** A paint-blend brush's ways of joining the carried colour to its own (PaintMixMode order). */
internal fun paintMixModeLabels(language: UiLanguage): List<String> = listOf(language.text("Normal", "正常"),
    language.text("Vivid", "鲜艳"), language.text("Deep", "深沉"), language.text("Multiply", "正片叠底"))
