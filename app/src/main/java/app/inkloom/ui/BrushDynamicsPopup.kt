package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.inkloom.brushpresetv5.BrushDynamicsChannels
import app.inkloom.brushpresetv5.BrushDynamicsValues
import app.inkloom.brushpresetv5.PressureCurveShape
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.Paper
import app.inkloom.ui.theme.SageContainer
import kotlin.math.roundToInt

private val PopupShape = RoundedCornerShape(12.dp)
private val ControlShape = RoundedCornerShape(8.dp)
private val PopupPadding = 10.dp
private val GraphSize = 200.dp
private val EdgeMargin = 8.dp
private val PresetShapes = listOf(PressureCurveShape.LINEAR, PressureCurveShape.SOFT, PressureCurveShape.HARD)

/**
 * The dynamics popup of the row [state] has open, beside that row. Every change applies to the brush
 * at once through [binding]; a tap outside closes it. Place it once next to the rows it serves.
 */
@Composable
internal fun BrushDynamicsPopupHost(state: BrushDynamicsPopupState, binding: BrushDynamicsBinding?) {
    val valueId = state.openId ?: return
    val values = binding?.values(valueId)
    if (binding == null || values == null) {
        LaunchedEffect(valueId) { state.close() }
        return
    }
    val hostView = LocalView.current
    val density = LocalDensity.current
    val gap = with(density) { 4.dp.roundToPx() }
    val margin = with(density) { EdgeMargin.roundToPx() }
    val anchor = state.anchors[valueId]
    val positioner = remember(hostView, anchor, gap, margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val frame = popupFrame(hostView, windowSize)
                val row = (anchor ?: anchorBounds).translate(frame.anchorOffset)
                return dynamicsPopupPosition(row, frame.visibleBounds, popupContentSize, layoutDirection, gap, margin)
            }
        }
    }
    Popup(popupPositionProvider = positioner, onDismissRequest = state::close,
        properties = PopupProperties(focusable = true, dismissOnBackPress = true, dismissOnClickOutside = true)) {
        val window = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
        val graph = minOf(GraphSize, window - EdgeMargin * 2 - PopupPadding * 2).coerceAtLeast(120.dp)
        val title = tr("${valueLabel(valueId)} dynamics", "${valueLabel(valueId)}动态")
        Surface(shape = PopupShape, color = Paper, shadowElevation = 6.dp,
            modifier = Modifier.border(1.dp, OutlineSoft, PopupShape).semantics { paneTitle = title }) {
            BrushDynamicsContent(values, binding, graph)
        }
    }
}

/** Pressure on/off, its curve with three presets and its minimum, then tilt and speed where offered. */
@Composable
internal fun BrushDynamicsContent(values: BrushDynamicsValues, binding: BrushDynamicsBinding, graph: Dp = GraphSize) {
    val channel = values.channel
    fun apply(finish: Boolean, edit: (app.inkloom.brushpresetv5.BrushPresetV5) -> app.inkloom.brushpresetv5.BrushPresetV5) {
        binding.onPreset(edit(binding.preset))
        if (finish) binding.onFinished()
    }
    Column(Modifier.width(graph + PopupPadding * 2).padding(PopupPadding), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        PropertySwitch(tr("Pressure", "笔压"), values.pressure, { on ->
            apply(finish = true) { BrushDynamicsChannels.withPressure(it, channel, on) }
        })
        if (values.pressure) {
            PressureCurveEditor(values.curve,
                onPoints = { points -> apply(finish = false) { BrushDynamicsChannels.withCurve(it, channel, points) } },
                description = tr("Pressure curve", "压力曲线"), graphSize = graph, onFinished = binding.onFinished)
            CurvePresets(values.shape) { shape -> apply(finish = true) { BrushDynamicsChannels.withShape(it, channel, shape) } }
            PropertyBar(tr("Minimum", "最小值"), values.minimum, values.minimumRange,
                onValue = { value -> apply(finish = false) { BrushDynamicsChannels.withMinimum(it, channel, value) } },
                onFinished = binding.onFinished, format = { "${(it * 100).roundToInt()}%" })
        }
        // CSP's other inputs: each a switch, and its own minimum while it is on.
        values.inputs.forEach { input ->
            val (label, minimumLabel) = when (input.ids.input) {
                app.inkloom.brushpresetv5.DynamicsInput.TILT -> tr("Tilt", "倾斜") to tr("Tilt minimum", "倾斜最小值")
                app.inkloom.brushpresetv5.DynamicsInput.SPEED -> tr("Speed", "速度") to tr("Speed minimum", "速度最小值")
                app.inkloom.brushpresetv5.DynamicsInput.RANDOM -> tr("Random", "随机") to tr("Random minimum", "随机最小值")
            }
            PropertySwitch(label, input.on, { on -> apply(finish = true) { BrushDynamicsChannels.withInput(it, input.ids, on) } })
            if (input.on) PropertyBar(minimumLabel, input.minimum, 0f..1f,
                onValue = { value -> apply(finish = false) { BrushDynamicsChannels.withInputMinimum(it, input.ids, value) } },
                onFinished = binding.onFinished, format = { "${(it * 100).roundToInt()}%" })
        }
    }
}

@Composable
private fun CurvePresets(current: PressureCurveShape, onShape: (PressureCurveShape) -> Unit) {
    val language = LocalUiLanguage.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PresetShapes.forEach { shape ->
            val on = shape == current
            val label = shape.localizedLabel(language)
            Box(Modifier.size(28.dp).clip(ControlShape).background(if (on) SageContainer else Field)
                .border(1.dp, OutlineSoft, ControlShape)
                .clickable(role = Role.Button) { if (!on) onShape(shape) }
                .semantics { contentDescription = label; selected = on },
                contentAlignment = Alignment.Center) {
                Icon(shape.icon(), null, Modifier.size(18.dp), tint = if (on) Ink else MutedInk)
            }
        }
    }
}

private fun PressureCurveShape.icon() = when (this) {
    PressureCurveShape.SOFT -> InkloomIcons.CurveSoft
    PressureCurveShape.HARD -> InkloomIcons.CurveHard
    else -> InkloomIcons.CurveLinear
}

@Composable
private fun valueLabel(valueId: String): String = when (valueId) {
    "size" -> tr("Size", "大小")
    "opacity" -> tr("Opacity", "不透明度")
    "flow" -> tr("Flow", "流量")
    else -> valueId
}
