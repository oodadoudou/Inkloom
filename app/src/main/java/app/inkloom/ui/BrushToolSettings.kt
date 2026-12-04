package app.inkloom.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.QuickBrushEditSession
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.isPinnableBrushOption
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/**
 * A brush's Tool Settings, as Clip Studio Paint's palette: a header (stroke, name, reset, wrench),
 * Size and Opacity on the context bar's scale, then the settings the user pinned. "More" lists
 * every other setting with its eye. A finished gesture hands the new settings to [onPreset] once.
 *
 * [onDynamics] gets the value's option id ("size", "opacity") from its dynamics button; without it
 * the rows have none.
 */
@Composable
internal fun BrushToolSettings(
    brush: ImportedBrush,
    size: Float,
    opacity: Float,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onPreset: (BrushPresetV5) -> Unit,
    onReset: (() -> Unit)?,
    onOpenDetail: () -> Unit,
    pins: List<String>,
    modifier: Modifier = Modifier,
    onValueFinished: () -> Unit = {},
    pixelSizes: Boolean = false,
    /** Liquify has no opacity in CSP: its brush shows Size alone. */
    showOpacity: Boolean = true,
    onPinned: (String, Boolean) -> Unit = { _, _ -> },
    onSaveAsInitial: (() -> Unit)? = null,
    onDynamics: ((String) -> Unit)? = null,
    dynamicsAnchor: (String) -> Modifier = { Modifier },
    /** Anti-aliasing's four buttons under Opacity, as CSP's Tool property; none without it. */
    onAntiAlias: ((Int) -> Unit)? = null,
    /** CSP's Dual brush switch, shown for a brush that has one. */
    onDualBrush: ((Boolean) -> Unit)? = null,
    /** CSP's sub tool lock in the header; none without [onLocked]. */
    locked: Boolean = false,
    onLocked: ((Boolean) -> Unit)? = null,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    val language = LocalUiLanguage.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        BrushSettingsHeader(brush, onReset, onOpenDetail, locked, onLocked)
        key(brush.id, brush.v5PresetJson) {
            val initial = remember { runCatching { QuickBrushEditSession.start(brush, allSettings(brush, pins)) } }
            var session by remember { mutableStateOf(initial.getOrNull()) }
            var error by remember { mutableStateOf<String?>(null) }
            val latestPreset by rememberUpdatedState(onPreset)
            fun cancel() { session = initial.getOrNull() }
            fun commit() {
                val draft = session ?: return
                if (draft.changed) runCatching { latestPreset(draft.current) }.onFailure { error = it.message; cancel() }
            }
            val preset = session?.current
            BrushSizeAndOpacity(size, opacity.takeIf { showOpacity }, onSize, onOpacity, onValueFinished, pixelSizes,
                sizeDynamics = preset?.dynamics?.pressure?.widthEnabled, opacityDynamics = preset?.dynamics?.pressure?.depositionEnabled,
                onDynamics = onDynamics, anchor = dynamicsAnchor)
            onAntiAlias?.let { AntiAliasRow(brush.antiAliasMode, it) }
            val dual = preset?.dual
            if (dual != null && onDualBrush != null) PropertySwitch(tr("Dual brush", "双重画笔"), dual.enabled, onDualBrush)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
            session?.let { draft ->
                val byId = draft.options.associateBy(BrushOptionDescriptor::id)
                val pinned = pins.mapNotNull(byId::get)
                @Composable fun SettingRow(option: BrushOptionDescriptor, rowModifier: Modifier = Modifier) = BrushSettingRow(
                    option, option.get(draft.current), language,
                    onValue = { session = requireNotNull(session).change(option.id, it) },
                    onFinished = ::commit, onCancel = ::cancel, modifier = rowModifier,
                )
                pinned.forEach { option ->
                    if (more) PinnableBrushSettingRow(option, pinned = true, onPinned = { on -> onPinned(option.id, on) }) { row -> SettingRow(option, row) }
                    else SettingRow(option)
                }
                // Below the brush's own rows, so those stay where the hand expects them.
                AntiOverflowRows(draft.current) { next -> runCatching { latestPreset(next) }.onFailure { failure -> error = failure.message } }
                MoreToggle(more) { more = !more }
                if (more) {
                    draft.options.filterNot { it in pinned }.forEach { option ->
                        PinnableBrushSettingRow(option, pinned = false, onPinned = { on -> onPinned(option.id, on) }) { row -> SettingRow(option, row) }
                    }
                    onSaveAsInitial?.let { save -> SaveAsInitialRow(save) }
                }
            }
        }
    }
}

/** Every setting this brush offers, pinned ones first in their order. */
private fun allSettings(brush: ImportedBrush, pins: List<String>): List<String> {
    val preset = runCatching { app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(brush) }.getOrNull() ?: return pins
    val offered = app.inkloom.brushpresetv5.BrushOptionDescriptors.productionPanels(preset)
        .flatMap { it.second }.map { it.id }.filter(::isPinnableBrushOption)
    return (pins + offered).distinct()
}

@Composable
private fun BrushSettingsHeader(brush: ImportedBrush, onReset: (() -> Unit)?, onOpenDetail: () -> Unit,
                                locked: Boolean, onLocked: ((Boolean) -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        BrushStrokePreview(brush, LocalUiLanguage.current, Modifier.size(56.dp, 28.dp))
        Text(brush.name, Modifier.weight(1f).padding(horizontal = 8.dp), color = Ink, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        onLocked?.let { toggle ->
            IconButton(onClick = { toggle(!locked) }, modifier = Modifier.size(32.dp).semantics { selected = locked }) {
                Icon(if (locked) InkloomIcons.Lock else InkloomIcons.LockOpen, tr("Lock brush", "锁定笔刷"), Modifier.size(18.dp),
                    tint = if (locked) Ink else MutedInk)
            }
        }
        IconButton(onClick = { onReset?.invoke() }, enabled = onReset != null, modifier = Modifier.size(32.dp)) {
            Icon(InkloomIcons.Reset, tr("Reset brush", "重置笔刷"), Modifier.size(18.dp), tint = if (onReset != null) Ink else OutlineSoft)
        }
        IconButton(onClick = onOpenDetail, modifier = Modifier.size(32.dp)) {
            Icon(InkloomIcons.Wrench, tr("All brush settings", "全部笔刷设置"), Modifier.size(18.dp), tint = Ink)
        }
    }
}

/** Size and Opacity on the context bar's own scale, so the two always show the same value. */
@Composable
private fun BrushSizeAndOpacity(
    size: Float,
    opacity: Float?,
    onSize: (Float) -> Unit,
    onOpacity: (Float) -> Unit,
    onFinished: () -> Unit,
    pixelSizes: Boolean,
    sizeDynamics: Boolean?,
    opacityDynamics: Boolean?,
    onDynamics: ((String) -> Unit)?,
    anchor: (String) -> Modifier,
) {
    fun state(on: Boolean?) = if (on == true) DynamicsState.ON else DynamicsState.OFF
    ToolSizeBar(size, onSize, onFinished, pixelSizes, state(sizeDynamics), onDynamics?.let { { it("size") } }, anchor("size"))
    if (opacity != null) PropertyBar(tr("Opacity", "不透明度"), (opacity * 100f).coerceIn(5f, 100f), 5f..100f, { onOpacity(it / 100f) }, onFinished,
        { "${it.toInt()}%" }, state(opacityDynamics), onDynamics?.let { { it("opacity") } }, modifier = anchor("opacity"))
}

/** A tool's size on the context bar's scale: square-root from 0.5 to 400 px, or whole pixels on a pixel page. */
@Composable
internal fun ToolSizeBar(
    size: Float,
    onSize: (Float) -> Unit,
    onFinished: () -> Unit,
    pixelSizes: Boolean,
    dynamics: DynamicsState? = null,
    onDynamics: (() -> Unit)? = null,
    anchor: Modifier = Modifier,
) {
    val label = tr("Size", "大小")
    if (pixelSizes) PropertyBar(label, size.coerceIn(ContextBarPixelSizes), ContextBarPixelSizes, { onSize(kotlin.math.round(it)) },
        onFinished, { "${kotlin.math.round(it).toInt()} px" }, dynamics, onDynamics, modifier = anchor)
    else PropertyBar(label, size.coerceIn(ContextBarSizes), ContextBarSizes, onSize, onFinished, ::brushSizeLabel, dynamics, onDynamics,
        modifier = anchor, toFraction = { ValueBarMath.sqrtFraction(it, ContextBarSizes) }, fromFraction = { ValueBarMath.sqrtValue(it, ContextBarSizes) })
}

@Composable
private fun MoreToggle(open: Boolean, onToggle: () -> Unit) {
    val label = if (open) tr("Less", "收起") else tr("More", "更多")
    val description = if (open) tr("Fewer brush settings", "收起笔刷设置") else tr("More brush settings", "更多笔刷设置")
    Row(
        Modifier.fillMaxWidth().height(28.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onToggle)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        HorizontalDivider(Modifier.weight(1f), color = OutlineSoft)
        Text(label, Modifier.padding(horizontal = 8.dp), color = MutedInk, fontSize = 11.sp)
        Icon(if (open) InkloomIcons.ChevronUp else InkloomIcons.ChevronDown, null, Modifier.size(14.dp), tint = MutedInk)
        androidx.compose.foundation.layout.Spacer(Modifier.width(8.dp))
        HorizontalDivider(Modifier.weight(1f), color = OutlineSoft)
    }
}

@Composable
private fun SaveAsInitialRow(onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onSave)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(InkloomIcons.Save, null, Modifier.size(16.dp), tint = Ink)
        Text(tr("Save as initial", "设为初始设置"), Modifier.padding(start = 8.dp), color = Ink, fontSize = 12.sp)
    }
}

/** The size bar with a row's dynamics hook: its button state, what it opens, and the popup's anchor. */
@Composable
internal fun ToolSizeBar(size: Float, onSize: (Float) -> Unit, onFinished: () -> Unit, pixelSizes: Boolean, modifier: DynamicsRowHook?) =
    ToolSizeBar(size, onSize, onFinished, pixelSizes, modifier?.state, modifier?.open, modifier?.anchor ?: Modifier)
