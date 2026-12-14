package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Field
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft
import app.inkloom.ui.theme.SageContainer

/** Whether a value follows pen pressure (or another input), shown on its row's trailing button. */
enum class DynamicsState { OFF, ON }

/** The height of one setting row ([PanelMetrics]). */
internal val PropertyRowHeight: Dp
    @Composable @ReadOnlyComposable get() = panelMetrics.rowHeight

private val RowHeight: Dp
    @Composable @ReadOnlyComposable get() = PropertyRowHeight
private val ControlShape = RoundedCornerShape(8.dp)
private val MenuShape = RoundedCornerShape(10.dp)

/** The gap between property rows in a column. */
internal val PropertyRowGap: Dp
    @Composable @ReadOnlyComposable get() = panelMetrics.rowGap

/**
 * One numeric setting as a value bar: label and value inside, drag anywhere, slow down by moving
 * away, tap to type in place, long-press an end to step. With [onDynamics], a 28 dp square button
 * beside the bar shows [dynamics] and opens the value's dynamics.
 *
 * Typing reads the number as shown: a 0..1 value printed as a percent takes "50" as half, unless
 * [parse] says otherwise.
 */
@Composable
internal fun PropertyBar(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValue: (Float) -> Unit,
    onFinished: () -> Unit,
    format: (Float) -> String,
    dynamics: DynamicsState? = null,
    onDynamics: (() -> Unit)? = null,
    toFraction: (Float) -> Float = { ValueBarMath.fraction(it, range) },
    fromFraction: (Float) -> Float = { range.start + it * (range.endInclusive - range.start) },
    modifier: Modifier = Modifier,
    step: Float? = ValueBarMath.defaultStep(range),
    parse: ((String) -> Float?)? = null,
    onCancel: (() -> Unit)? = null,
) {
    val percent = ValueBarMath.percentOfUnit(format(value), range)
    ValueBar(
        label, value.coerceIn(range.start, range.endInclusive), range, onValue, modifier.fillMaxWidth(),
        format = format, onChangeFinished = onFinished, height = RowHeight,
        toFraction = toFraction, fromFraction = fromFraction, step = step,
        parse = parse ?: { ValueBarMath.typed(it, range, percent) }, onCancel = onCancel,
        trailing = onDynamics?.let { open -> { DynamicsButton(label, dynamics ?: DynamicsState.OFF, open) } },
    )
}

@Composable
private fun DynamicsButton(label: String, state: DynamicsState, onClick: () -> Unit) {
    val description = tr("$label dynamics", "$label 动态")
    val on = state == DynamicsState.ON
    val stateText = if (on) tr("On", "开") else tr("Off", "关")
    Box(
        Modifier.size(minOf(RowHeight, 28.dp)).clip(ControlShape).background(if (on) SageContainer else Field)
            .border(1.dp, OutlineSoft, ControlShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description; stateDescription = stateText; selected = on },
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (on) InkloomIcons.Dynamics else InkloomIcons.DynamicsOff, null, Modifier.size(18.dp), tint = if (on) Ink else MutedInk)
    }
}

/** An on/off setting: the label and a switch, with the whole row as one target. */
@Composable
internal fun PropertySwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().heightIn(min = RowHeight).clip(ControlShape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChecked),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), color = Ink, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        // A dense row draws the switch smaller, so the row keeps the dense height.
        val scale = if (panelMetrics.compact) .75f else 1f
        Switch(checked = checked, onCheckedChange = null,
            modifier = if (scale < 1f) Modifier.size(52.dp * scale, 32.dp * scale).scale(scale) else Modifier)
    }
}

/**
 * A setting with a few named values: a boxed field showing the current one, which opens a menu.
 * Without [showLabel] the field shows the value alone, for a narrow spot; the label is still read out.
 */
@Composable
internal fun PropertyChoice(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier,
                            showLabel: Boolean = true,
                            /** A small picture in front of an option in the menu, such as a texture's swatch. */
                            picture: ((Int) -> androidx.compose.ui.graphics.ImageBitmap?)? = null) {
    var open by remember { mutableStateOf(false) }
    val current = options.getOrNull(selected).orEmpty()
    Box(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().height(RowHeight).clip(ControlShape).background(Field)
                .border(1.dp, OutlineSoft, ControlShape)
                .clickable(enabled = options.isNotEmpty(), role = Role.DropdownList) { open = true }
                .semantics { contentDescription = label; stateDescription = current; role = Role.DropdownList }
                .padding(start = if (showLabel) 10.dp else 6.dp, end = if (showLabel) 6.dp else 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The label keeps its own width and the value gives way: a long value (a sampling mode's
            // full name) ellipsizes itself instead of squeezing the label down to "…".
            if (showLabel) {
                Text(label, color = MutedInk, fontSize = 12.sp, maxLines = 1, softWrap = false)
                Spacer(Modifier.width(8.dp))
            }
            Text(current, Modifier.weight(1f), color = Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = if (showLabel) TextAlign.End else null)
            Icon(InkloomIcons.ChevronDown, null, Modifier.padding(start = 2.dp).size(16.dp), tint = MutedInk)
        }
        DropdownMenu(open, { open = false }, shape = MenuShape) {
            options.forEachIndexed { index, name ->
                val swatch = picture?.invoke(index)
                StudioMenuItem(
                    text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = { open = false; if (index != selected) onSelect(index) },
                    leadingIcon = swatch?.let { image -> {
                        androidx.compose.foundation.Image(image, null, Modifier.size(28.dp).clip(RoundedCornerShape(4.dp)))
                    } },
                    modifier = Modifier.semantics { this.selected = index == selected },
                    trailingIcon = if (index == selected) ({ Icon(InkloomIcons.Check, null, Modifier.size(16.dp)) }) else null,
                )
            }
        }
    }
}
