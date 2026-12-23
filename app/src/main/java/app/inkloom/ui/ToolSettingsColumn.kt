package app.inkloom.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/**
 * A value a tool setting can also show as a value bar outside its palette (the context bar): its
 * current value, range, how it prints, and where a change goes.
 */
internal class ToolSettingValue(
    val value: Float,
    val range: ClosedFloatingPointRange<Float>,
    val format: (Float) -> String,
    val onValue: (Float) -> Unit,
    val toFraction: ((Float) -> Float)? = null,
    val fromFraction: ((Float) -> Float)? = null,
)

/**
 * One row of a tool's Tool Settings: [id] is what the eye pins, [label] names it for the eye, [row]
 * draws it. [value] is set for numeric settings, which the context bar can show as a bar too.
 * [pinnable] false keeps a row always shown (commands, the gradient bar).
 */
internal class ToolSetting(
    val id: String,
    val label: String,
    val value: ToolSettingValue? = null,
    val pinnable: Boolean = true,
    /** How the context bar shows it when pinned; settings without one stay in the palette. */
    val compact: (@Composable () -> Unit)? = null,
    /** Shown in the palette whatever is pinned, in its place among the others like it: the options a tool's work rests on. */
    val always: Boolean = false,
    val row: @Composable (Modifier) -> Unit,
) {
    fun alwaysShown(): ToolSetting = ToolSetting(id, label, value, pinnable, compact, always = true, row)
}

/** A numeric setting as a [PropertyBar]: its row and its context-bar value from one description. */
internal fun barSetting(id: String, label: String, value: ToolSettingValue): ToolSetting =
    ToolSetting(id, label, value, compact = {
        ValueBar(label, value.value, value.range, value.onValue, Modifier.width(ContextBarValueWidth), format = value.format, height = 36.dp,
            toFraction = value.toFraction ?: { ValueBarMath.fraction(it, value.range) },
            fromFraction = value.fromFraction ?: { value.range.start + it * (value.range.endInclusive - value.range.start) },
            parse = { ValueBarMath.typed(it, value.range, ValueBarMath.percentOfUnit(value.format(value.value), value.range)) })
    }) { modifier ->
        PropertyBar(label, value.value, value.range, value.onValue, {}, value.format,
            toFraction = value.toFraction ?: { ValueBarMath.fraction(it, value.range) },
            fromFraction = value.fromFraction ?: { value.range.start + it * (value.range.endInclusive - value.range.start) },
            modifier = modifier)
    }

/** An on/off setting as a [PropertySwitch]. */
internal fun switchSetting(id: String, label: String, checked: Boolean, onChecked: (Boolean) -> Unit): ToolSetting =
    ToolSetting(id, label) { modifier -> PropertySwitch(label, checked, onChecked, modifier) }

/** A setting with a few named values as a [PropertyChoice]. */
internal fun choiceSetting(id: String, label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit): ToolSetting =
    ToolSetting(id, label) { modifier -> PropertyChoice(label, options, selected, onSelect, modifier) }

/** A setting whose few values are all listed, one radio button each, as a list of modes. */
internal fun radioSetting(id: String, label: String, options: List<String>, selected: Int, pinnable: Boolean = true,
                          onSelect: (Int) -> Unit): ToolSetting =
    ToolSetting(id, label, pinnable = pinnable) { modifier ->
        Column(modifier.fillMaxWidth().selectableGroup().semantics { contentDescription = label }) {
            options.forEachIndexed { index, name ->
                Row(Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(6.dp))
                    .selectable(index == selected, role = Role.RadioButton) { if (index != selected) onSelect(index) },
                    verticalAlignment = Alignment.CenterVertically) {
                    StudioRadioButton(index == selected, null, Modifier.size(28.dp))
                    Text(name, color = Ink, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }

/** The pinned settings among [settings], in [pins] order, then those that are never pinned. */
internal fun shownToolSettings(settings: List<ToolSetting>, pins: List<String>): List<ToolSetting> {
    val byId = settings.associateBy(ToolSetting::id)
    val pinned = pins.distinct().mapNotNull(byId::get).filter(ToolSetting::pinnable)
    return pinned + settings.filterNot(ToolSetting::pinnable)
}

/** What the palette lists before "More": the settings always shown, in list order, then the pinned ones as [shownToolSettings] has them. */
internal fun paletteToolSettings(settings: List<ToolSetting>, pins: List<String>): List<ToolSetting> {
    val (always, rest) = settings.partition(ToolSetting::always)
    return always + shownToolSettings(rest, pins)
}

/** The width of a setting's bar in the context bar. */
internal val ContextBarValueWidth = 150.dp

/** At most this many pinned settings ride in the context bar; the rest stay in the palette. */
internal const val ContextBarSettingLimit = 3

/**
 * How many pinned bars fit beside the tool chip in a canvas area [areaWidthDp] wide: one on a
 * phone, two on a small tablet, three on a large one, so the bar never runs off the screen.
 */
internal fun contextBarSettingRoom(areaWidthDp: Float): Int = when {
    areaWidthDp < 360f -> 0
    areaWidthDp < 480f -> 1
    areaWidthDp < 760f -> 2
    else -> ContextBarSettingLimit
}

/** The pinned settings the context bar shows, in pin order, at most [limit]. */
internal fun contextBarSettings(settings: List<ToolSetting>, pins: List<String>, limit: Int = ContextBarSettingLimit): List<ToolSetting> =
    shownToolSettings(settings, pins).filter { it.pinnable && it.compact != null }.take(limit.coerceIn(0, ContextBarSettingLimit))

/** Test tag of the "More" divider that lists a tool's other settings with their eyes. */
internal const val ToolSettingsMoreTag = "tool-settings-more"

/** Test tag of the Tool property pane, docked or in a tool's pop-up. */
internal const val ToolPropertiesTag = "tool-properties"

/**
 * A tool's Tool Settings, as the palette: the pinned settings (and the fixed ones); "More" lists
 * every other setting, each with an eye that pins it to the palette and the context bar.
 */
@Composable
internal fun ToolSettingsColumn(
    settings: List<ToolSetting>,
    pins: List<String>,
    onPinned: (String, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    val shown = paletteToolSettings(settings, pins)
    val hidden = settings.filter { it.pinnable && it !in shown }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        shown.forEach { setting ->
            if (more && setting.pinnable && !setting.always) PinnedToolSettingRow(setting, pinned = true, onPinned)
            else setting.row(Modifier.fillMaxWidth())
        }
        if (hidden.isNotEmpty() || shown.any { it.pinnable && !it.always }) MoreSettingsToggle(more) { more = !more }
        if (more) hidden.forEach { setting -> PinnedToolSettingRow(setting, pinned = false, onPinned) }
    }
}

@Composable
private fun PinnedToolSettingRow(setting: ToolSetting, pinned: Boolean, onPinned: (String, Boolean) -> Unit) {
    val description = if (pinned) tr("Hide ${setting.label} from tool settings", "从工具属性中隐藏${setting.label}")
        else tr("Show ${setting.label} in tool settings", "在工具属性中显示${setting.label}")
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton({ onPinned(setting.id, !pinned) }, Modifier.size(28.dp).semantics { selected = pinned }) {
            Icon(if (pinned) InkloomIcons.Eye else InkloomIcons.EyeOff, description, Modifier.size(16.dp), tint = if (pinned) Ink else MutedInk)
        }
        Spacer(Modifier.width(4.dp))
        setting.row(Modifier.weight(1f))
    }
}

/** The divider that opens and closes the list of every other setting. */
@Composable
internal fun MoreSettingsToggle(open: Boolean, onToggle: () -> Unit) {
    val label = if (open) tr("Less", "收起") else tr("More", "更多")
    val description = if (open) tr("Fewer tool settings", "收起工具设置") else tr("More tool settings", "更多工具设置")
    Row(
        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) { contentDescription = description }.testTag(ToolSettingsMoreTag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = OutlineSoft)
        Text(label, Modifier.padding(horizontal = 8.dp), color = MutedInk, fontSize = 11.sp)
        Icon(if (open) InkloomIcons.ChevronUp else InkloomIcons.ChevronDown, null, Modifier.size(14.dp), tint = MutedInk)
        Spacer(Modifier.width(8.dp))
        HorizontalDivider(Modifier.weight(1f), color = OutlineSoft)
    }
}
