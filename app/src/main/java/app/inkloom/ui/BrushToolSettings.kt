package app.inkloom.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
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
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.QuickBrushEditSession
import app.inkloom.model.BrushToolRole
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.isPinnableBrushOption
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.OutlineSoft

/**
 * A brush's Tool Settings, as the palette: a header (stroke, name, reset, wrench),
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
    /** Liquify has no opacity: its brush shows Size alone. */
    showOpacity: Boolean = true,
    onPinned: (String, Boolean) -> Unit = { _, _ -> },
    onSaveAsInitial: (() -> Unit)? = null,
    onDynamics: ((String) -> Unit)? = null,
    dynamicsAnchor: (String) -> Modifier = { Modifier },
    /** Anti-aliasing's four buttons under Opacity, as the Tool property; none without it. */
    onAntiAlias: ((Int) -> Unit)? = null,
    /** Dual brush switch, shown for a brush that has one. */
    onDualBrush: ((Boolean) -> Unit)? = null,
    /** The sub tool lock in the header; none without [onLocked]. */
    locked: Boolean = false,
    onLocked: ((Boolean) -> Unit)? = null,
) {
    var more by rememberSaveable { mutableStateOf(false) }
    val language = LocalUiLanguage.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
        BrushSettingsHeader(brush, onReset, onOpenDetail, locked, onLocked)
        val compact = LocalCompactPanels.current
        key(brush.id, brush.v5PresetJson, compact) {
            val leading = if (compact) pins + CompactHeadOptions + MinimumSizeOption + MinimumOpacityOption + CompactBrushOrder +
                CompactPressureSwitches.values else pins
            val initial = remember { runCatching { QuickBrushEditSession.start(brush, allSettings(brush, leading)) } }
            var session by remember { mutableStateOf(initial.getOrNull()) }
            var error by remember { mutableStateOf<String?>(null) }
            val latestPreset by rememberUpdatedState(onPreset)
            fun cancel() { session = initial.getOrNull() }
            fun commit() {
                val draft = session ?: return
                if (draft.changed) runCatching { latestPreset(draft.current) }.onFailure { error = it.message; cancel() }
            }
            val preset = session?.current
            val byId = session?.options?.associateBy(BrushOptionDescriptor::id).orEmpty()
            @Composable fun SettingRow(option: BrushOptionDescriptor, rowModifier: Modifier = Modifier) = BrushSettingRow(
                option, option.get(requireNotNull(session).current), language,
                onValue = { session = requireNotNull(session).change(option.id, it) },
                onFinished = ::commit, onCancel = ::cancel, modifier = rowModifier,
            )
            fun state(on: Boolean?) = if (on == true) DynamicsState.ON else DynamicsState.OFF
            /** A value with its pressure switch on the row, as the row's pressure button. */
            @Composable fun PressureRow(option: BrushOptionDescriptor) {
                val switch = CompactPressureSwitches[option.id]?.let(byId::get)
                val draft = session
                if (switch == null || draft == null) SettingRow(option)
                else {
                    val on = switch.get(draft.current) >= .5f
                    PropertyBar(brushSettingLabel(option, language), option.get(draft.current), option.valueRange,
                        { session = requireNotNull(session).change(option.id, it) }, ::commit, brushSettingFormat(option),
                        state(on), { session = requireNotNull(session).change(switch.id, if (on) 0f else 1f); commit() }, onCancel = ::cancel)
                }
            }
            // A compact column keeps one order for every brush: the mode and the tip's edge, each
            // minimum under its own bar, then the everyday settings, then whatever else the user pinned.
            val fixed = if (compact) CompactBrushOrder.filter { it in byId } else emptyList()
            // The five edges set hardness with flow, or a blend brush's own hardness; elsewhere it is a bar.
            val edges = "hardness" in byId && ("flow" in byId || preset?.blend != null)
            val mode = if (compact) CompactHeadOptions.take(2).firstOrNull { it in byId }?.let(byId::get) else null
            if (compact && session != null) CompactHeadRow(mode, requireNotNull(session).current, edges, language,
                onMode = { value -> session = requireNotNull(session).change(requireNotNull(mode).id, value.toFloat()); commit() },
                onEdge = { step ->
                    val chosen = app.inkloom.brushpresetv5.EdgeSoftness.stepsFor(requireNotNull(session).current)[step]
                    session = requireNotNull(session).change("hardness", chosen.hardness)
                        .let { if ("flow" in byId) it.change("flow", chosen.flow) else it }
                    commit()
                })
            ToolSizeBar(size, onSize, onValueFinished, pixelSizes, state(preset?.dynamics?.pressure?.widthEnabled),
                onDynamics?.let { { it("size") } }, dynamicsAnchor("size"))
            if (compact) byId[MinimumSizeOption]?.let { PressureRow(it) }
            if (showOpacity) {
                PropertyBar(tr("Opacity", "不透明度"), (opacity * 100f).coerceIn(5f, 100f), 5f..100f, { onOpacity(it / 100f) }, onValueFinished,
                    { "${it.toInt()}%" }, state(preset?.dynamics?.pressure?.depositionEnabled), onDynamics?.let { { it("opacity") } },
                    modifier = dynamicsAnchor("opacity"))
                if (compact) byId[MinimumOpacityOption]?.let { PressureRow(it) }
            }
            // A blend brush moves the page's own pixels: it has no outline to smooth, paper or lines to keep within.
            val paints = brush.toolBinding.role == BrushToolRole.PAINT || brush.toolBinding.role == BrushToolRole.ERASE
            if (paints) onAntiAlias?.let { AntiAliasRow(brush.antiAliasMode, it) }
            // Shape and texture under the minimums, as in the reference; not for Liquify or a pixel page's brush.
            if (showOpacity && !pixelSizes && paints) preset?.let { current ->
                BrushMaterialRows(current, { next -> runCatching { latestPreset(next) }.onFailure { failure -> error = failure.message } },
                    { message -> error = message })
            }
            val dual = preset?.dual
            if (dual != null && onDualBrush != null) PropertySwitch(tr("Dual brush", "双重画笔"), dual.enabled, onDualBrush)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
            session?.let { draft ->
                fixed.forEach { id -> PressureRow(byId.getValue(id)) }
                val placed = if (compact) fixed.toSet() + MinimumSizeOption + MinimumOpacityOption + listOfNotNull(mode?.id) +
                    CompactPressureSwitches.filterKeys { it in byId }.values else emptySet()
                val pinned = pins.filterNot { it in placed }.mapNotNull(byId::get)
                pinned.forEach { option ->
                    if (more) PinnableBrushSettingRow(option, pinned = true, onPinned = { on -> onPinned(option.id, on) }) { row -> SettingRow(option, row) }
                    else SettingRow(option)
                }
                // Below the brush's own rows, so those stay where the hand expects them.
                if (paints) AntiOverflowRows(draft.current) { next -> runCatching { latestPreset(next) }.onFailure { failure -> error = failure.message } }
                MoreToggle(more) { more = !more }
                if (more) {
                    draft.options.filterNot { it in pinned || it.id in placed }.forEach { option ->
                        PinnableBrushSettingRow(option, pinned = false, onPinned = { on -> onPinned(option.id, on) }) { row -> SettingRow(option, row) }
                    }
                    onSaveAsInitial?.let { save -> SaveAsInitialRow(save) }
                }
            }
        }
    }
}

/** The minimums that sit under Size and Opacity in a compact column. */
private const val MinimumSizeOption = "pressureSizeMinimum"
private const val MinimumOpacityOption = "pressureOpacityMinimum"

/**
 * A compact column's settings after Size and Opacity, for every brush that has them: grain, then
 * how paint mixes (blending, water, persistence, keep opacity) and the pressure that only blurs;
 * for a smudge or blur brush, its own rows.
 */
internal val CompactBrushOrder = listOf(
    "paperGrainStrength", "textureDensity",
    "paintBlending", "paintWater", "paintPersistence", "keepOpacityEnabled", "blurPressure",
    "blendColoringEnabled", "blendColoring", "blendSmudgeOnlyPressure", "blendBlurWidth",
)

/**
 * The compact column's first row: how a paint-blend brush mixes, or how any other brush composites
 * (the first of the two it has), beside the edge buttons, which set hardness and flow.
 */
internal val CompactHeadOptions = listOf("paintMixMode", "blendMode", "hardness", "flow")

/** Pressure switches a compact column shows as their value's pressure button, by that value. */
internal val CompactPressureSwitches = mapOf(
    MinimumSizeOption to "pressureSizeEnabled", MinimumOpacityOption to "pressureOpacityEnabled",
    "paintBlending" to "blendingPressureEnabled", "paintWater" to "waterPressureEnabled",
)

/** The mode as a menu beside the five edge buttons; either one alone when the brush lacks the other. */
@Composable
private fun CompactHeadRow(mode: BrushOptionDescriptor?, preset: BrushPresetV5, edge: Boolean, language: UiLanguage,
                           onMode: (Int) -> Unit, onEdge: (Int) -> Unit) {
    if (mode == null && !edge) return
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (mode != null) {
            val labels = if (mode.id == "paintMixMode") paintMixModeLabels(language) else BrushBlendMode.entries.map { it.localizedLabel(language) }
            PropertyChoice(brushSettingLabel(mode, language), labels, mode.get(preset).toInt(), onMode, Modifier.weight(1f), showLabel = !edge)
        } else androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
        if (edge) EdgeSoftnessButtons(app.inkloom.brushpresetv5.EdgeSoftness.stepOf(preset), onEdge)
    }
}

/** Every setting this brush offers, pinned ones first in their order. */
private fun allSettings(brush: ImportedBrush, pins: List<String>): List<String> {
    val preset = runCatching { app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(brush) }.getOrNull() ?: return pins
    val offered = app.inkloom.brushpresetv5.BrushOptionDescriptors.offered(brush, preset)
        .flatMap { it.second }.map { it.id }.filter(::isPinnableBrushOption)
    return (pins + offered).distinct()
}

@Composable
private fun BrushSettingsHeader(brush: ImportedBrush, onReset: (() -> Unit)?, onOpenDetail: () -> Unit,
                                locked: Boolean, onLocked: ((Boolean) -> Unit)?) {
    Row(Modifier.fillMaxWidth().height(panelMetrics.settingsHeader), verticalAlignment = Alignment.CenterVertically) {
        BrushStrokePreview(brush, LocalUiLanguage.current, Modifier.size(56.dp, panelMetrics.settingsHeader - 12.dp))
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

/** A tool's size on the context bar's scale: logarithmic from 0.5 to 5000 px ([BrushSizeLimits]), or whole pixels on a pixel page. */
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
    val bridge = LocalEditorBridge.current
    if (pixelSizes) PropertyBar(label, size.coerceIn(ContextBarPixelSizes), ContextBarPixelSizes, { onSize(kotlin.math.round(it)) },
        onFinished, { "${kotlin.math.round(it).toInt()} px" }, dynamics, onDynamics, modifier = anchor)
    // The compact settings give the bar a multiplier menu, ×0.1 to ×50, each with its own linear range.
    else if (LocalCompactPanels.current && bridge != null) {
        val scale = app.inkloom.settings.BrushSizeScale.shown(bridge.appSettings.brushSizeScale, size)
        Row(verticalAlignment = Alignment.CenterVertically) {
            BrushSizeScaleButton(scale) { chosen ->
                bridge.changeSettings { it.copy(brushSizeScale = chosen) }
                val next = app.inkloom.settings.BrushSizeScale.sizeAfterChoosing(chosen, size)
                if (next != size) { onSize(next); onFinished() }
            }
            PropertyBar(label, size, scale.range, onSize, onFinished, BrushLength, dynamics, onDynamics, modifier = anchor.weight(1f))
        }
    }
    else PropertyBar(label, size.coerceIn(ContextBarSizes), ContextBarSizes, onSize, onFinished, BrushLength, dynamics, onDynamics,
        modifier = anchor, toFraction = app.inkloom.document.BrushSizeLimits::fraction, fromFraction = app.inkloom.document.BrushSizeLimits::size)
}

/** The size multiplier: shows the current one (×1) and lists all five with their ranges. */
@Composable
private fun BrushSizeScaleButton(scale: app.inkloom.settings.BrushSizeScale, onChoose: (app.inkloom.settings.BrushSizeScale) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val description = tr("Size range ${scale.label}", "大小倍率 ${scale.label}")
    Box {
        Box(Modifier.width(PanelMetrics.SizeScaleButton).height(PropertyRowHeight).clip(RoundedCornerShape(4.dp))
            .clickable(role = Role.Button) { open = true }.semantics { contentDescription = description },
            contentAlignment = Alignment.Center) {
            Text(scale.label, fontSize = 10.sp, color = Ink, maxLines = 1)
        }
        DropdownMenu(open, { open = false }) {
            app.inkloom.settings.BrushSizeScale.entries.forEach { option ->
                fun number(value: Float) = if (value % 1f == 0f) value.toInt().toString() else value.toString()
                StudioMenuItem(text = { Text("${option.label}  (${number(option.range.start)}–${number(option.range.endInclusive)})", fontSize = 13.sp) },
                    leadingIcon = { if (option == scale) Icon(InkloomIcons.Check, null) },
                    onClick = { open = false; onChoose(option) })
            }
        }
    }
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
