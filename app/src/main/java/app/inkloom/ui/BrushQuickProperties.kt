package app.inkloom.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.inkloom.brushpresetv5.BrushOptionDescriptor
import app.inkloom.brushpresetv5.BrushPresetV5Codec
import app.inkloom.brushpresetv5.PressureCurveShape
import app.inkloom.brushpresetv5.QuickBrushEditSession
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import java.util.Locale

/** The brush's pinned settings, each a property row. A changed gesture commits once; a cancel rolls back. */
@Composable
internal fun BrushQuickProperties(
    brush: ImportedBrush,
    language: UiLanguage,
    onCommit: (ImportedBrush) -> Unit,
    onEdit: () -> Unit,
) {
    val pins = pinnedBrushOptions(brush)
    key(brush.id, brush.v5PresetJson, pins) {
        val initial = remember { runCatching { QuickBrushEditSession.start(brush, pins) } }
        var session by remember { mutableStateOf(initial.getOrNull()) }
        var error by remember { mutableStateOf(initial.exceptionOrNull()?.message) }
        val latestCommit by rememberUpdatedState(onCommit)
        val source = initial.getOrNull()
        fun cancel() { session = source }
        fun commit() {
            val draft = session ?: return
            if (!draft.changed) return
            runCatching { draft.commit(language.text("${brush.name} - Modified", "${brush.name} - 修改")) }
                .onSuccess { latestCommit(it) }
                .onFailure { error = it.message; cancel() }
        }
        Column(Modifier.width(320.dp).heightIn(max = 480.dp).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
            Text(brush.name, style = MaterialTheme.typography.titleMedium)
            if (brush.format == BrushFormat.SYSTEM) {
                Text(language.text("Changes create your own copy.", "修改后将创建你的笔刷副本。"), style = MaterialTheme.typography.bodySmall)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            session?.let { draft ->
                draft.options.forEach { option ->
                    QuickPropertyRow(option, option.get(draft.current), quickLabel(option, language), language,
                        onValue = { session = requireNotNull(session).change(option.id, it) },
                        onFinished = ::commit, onCancel = ::cancel)
                }
            }
            TextButton(onClick = { cancel(); onEdit() }, modifier = Modifier.fillMaxWidth()) {
                Text(language.text("Open full brush editor", "打开完整笔刷编辑器"))
            }
        }
    }
}

/** The brush's pinned option ids, refreshed whenever a pin changes anywhere. */
@Composable
internal fun pinnedBrushOptions(brush: ImportedBrush): List<String> {
    val store = rememberBrushPropertyPinStore()
    var revision by remember { mutableIntStateOf(0) }
    LaunchedEffect(store) { store.changes.collect { revision++ } }
    return remember(brush.id, brush.v5PresetJson, brush.derivedFromFactoryId, revision) {
        brush.v5PresetJson?.let(BrushPresetV5Codec::decodeOrNull)?.let { store.pinned(brush, it) }.orEmpty()
    }
}

@Composable
internal fun rememberBrushPropertyPinStore(): app.inkloom.settings.PreferenceBrushPropertyPinStore {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) { app.inkloom.settings.PreferenceBrushPropertyPinStore.of(context) }
}

@Composable
private fun QuickPropertyRow(
    option: BrushOptionDescriptor,
    value: Float,
    label: String,
    language: UiLanguage,
    onValue: (Float) -> Unit,
    onFinished: () -> Unit,
    onCancel: () -> Unit,
) {
    when {
        option.id.endsWith("Enabled") -> PropertySwitch(label, value >= .5f, { onValue(if (it) 1f else 0f); onFinished() })
        option.id.endsWith("CurveShape") -> {
            val current = PressureCurveShape.entries.getOrElse(value.toInt()) { PressureCurveShape.LINEAR }
            val shapes = PressureCurveShape.entries.filter { it != PressureCurveShape.CUSTOM || it == current }
            PropertyChoice(label, shapes.map { it.localizedLabel(language) }, shapes.indexOf(current),
                { onValue(shapes[it].ordinal.toFloat()); onFinished() })
        }
        else -> PropertyBar(label, value, option.valueRange, onValue, onFinished, quickFormat(option), onCancel = onCancel)
    }
}

private fun quickFormat(option: BrushOptionDescriptor): (Float) -> String {
    val range = option.valueRange
    return when {
        option.id.endsWith("rotation", ignoreCase = true) -> { value -> String.format(Locale.ROOT, "%.0f°", value) }
        range.start >= 0f && range.endInclusive <= 1f -> { value -> String.format(Locale.ROOT, "%.0f%%", value * 100f) }
        range.endInclusive - range.start > 10f -> { value -> String.format(Locale.ROOT, "%.0f", value) }
        else -> { value -> String.format(Locale.ROOT, "%.2f", value) }
    }
}

private fun quickLabel(option: BrushOptionDescriptor, language: UiLanguage): String = when (option.id) {
    "flow" -> language.text("Flow", "流量")
    "pressureSizeEnabled" -> language.text("Pressure controls size", "笔压控制尺寸")
    "smoothing" -> language.text("Stabilization", "防抖")
    "rotation" -> language.text("Direction", "方向")
    "hardness" -> language.text("Hardness", "硬度")
    "paperGrainDensity" -> language.text("Paper density", "纸纹浓度")
    else -> runCatching { option.localizedLabel(language) }.getOrDefault(option.label)
}
