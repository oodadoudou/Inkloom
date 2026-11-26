package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.inkloom.brushpresetv5.*
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushStudioCategoryStore
import app.inkloom.settings.UiLanguage
import app.inkloom.settings.text
import app.inkloom.ui.theme.Ink
import app.inkloom.ui.theme.Paper

/**
 * The working copy is isolated until Done; every visible parameter reaches the real compiler.
 * [brush] is the library record whose Tool Settings the eyes pin; [canvasSize] is the size the
 * brush draws at, edited live in place of the preset's default (hidden when null).
 */
@Composable
fun BrushEditorV1Dialog(
    source: OwnedBrushPreset,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSaveAs: (BrushPresetV5) -> Unit,
    onSaveInPlace: (BrushPresetV5) -> Unit,
    onResetToFactory: (() -> Unit)?,
    onDelete: () -> Unit,
    brush: ImportedBrush? = null,
    canvasSize: BrushStudioSize? = null,
) {
    val context = LocalContext.current
    val sources = remember(source.id) { BrushSourceWorkspace(context) }
    DisposableEffect(sources) { onDispose { sources.close() } }
    val categories = remember(context) { BrushStudioCategoryStore.of(context) }
    var sourceRole by remember { mutableStateOf<BrushSourceRole?>(null) }
    var sourceIndex by remember { mutableIntStateOf(0) }
    fun saveInPlace(value: BrushPresetV5) { onSaveInPlace(value); sources.retain(value) }
    fun saveAs(value: BrushPresetV5) { onSaveAs(value); sources.retain(value) }
    var session by remember(source.id) { mutableStateOf(EditorWorkingCopy.start(source)) }
    val language = settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    val copyName = session.current.identity.name + tr(" - Copy", " - 副本")
    var saveAsOpen by remember { mutableStateOf(false) }
    var saveAsName by remember(source.id) { mutableStateOf(copyName) }
    var liveSize by remember(source.id) { mutableFloatStateOf(canvasSize?.value ?: 0f) }
    val panels = remember(session.current) { BrushStudioLayout.panels(BrushOptionDescriptors.productionPanels(session.current)) }
    var selectedGroup by remember(source.id) {
        mutableStateOf(BrushStudioLayout.initial(panels.map { it.first }, categories.load(source.id)))
    }
    val pins = rememberBrushStudioPins(remember(source.id, brush) { brush ?: source.pinTarget() }, session.current)
    val edited = session.current != source.preset
    val actions = BrushStudioActions(
        onReset = onResetToFactory ?: if (edited) ({ session = EditorWorkingCopy.start(source) }) else null,
        onDuplicate = {
            saveAs((if (source.isFactory) session.commit(copyName) else session.commitAsNew(copyName)).preset)
        },
        onSaveAs = { saveAsOpen = true },
        onDelete = if (source.isFactory) null else onDelete,
        onCancel = onDismiss,
        onDone = { if (source.isFactory) saveAsOpen = true else saveInPlace(session.current) },
    )

    Dialog(onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        CompositionLocalProvider(LocalUiLanguage provides language) {
            StudioFrame {
                BrushStudioHeader(session.current.identity.name, language, actions)
                HorizontalDivider()
                StudioBody(
                    panels = panels,
                    selected = selectedGroup,
                    onSelect = { selectedGroup = it; categories.save(source.id, it) },
                    padPreset = session.current,
                    padSize = canvasSize?.let { liveSize },
                    settings = settings,
                ) { group, options ->
                    studioRows(group, options, session.current, language, pins,
                        size = canvasSize?.let { size -> StudioSizeRow(size, liveSize) { liveSize = it; size.onValue(it) } },
                        onOpenSource = { role, index -> sourceIndex = index; sourceRole = role },
                        onValue = { session = session.withValue(it) })
                }
            }
        }
    }
    sourceRole?.let { role -> BrushSourceEditor(session.current, role, sources, language,
        onDismiss = { sourceRole = null }, onApply = { session = session.withValue(it); sourceRole = null }, initialIndex = sourceIndex) }
    if (saveAsOpen) StudioDialog(
        onDismissRequest = { saveAsOpen = false },
        title = { Text(tr("Save brush as", "笔刷另存为")) },
        text = { StudioOutlinedTextField(saveAsName, { saveAsName = it },
            label = { Text(tr("Brush name", "笔刷名称")) }, singleLine = true) },
        confirmButton = { TextButton(enabled = saveAsName.isNotBlank(), onClick = {
            val result = if (source.isFactory) session.commit(saveAsName.trim()) else session.commitAsNew(saveAsName.trim())
            saveAs(result.preset)
        }) { Text(tr("Save", "保存")) } },
        dismissButton = { TextButton(onClick = { saveAsOpen = false }) { Text(tr("Cancel", "取消")) } },
    )
}

/** The canvas size row's state, kept by the dialog so the pad follows it. */
private class StudioSizeRow(val size: BrushStudioSize, val value: Float, val onValue: (Float) -> Unit)

@Composable
private fun StudioFrame(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding().padding(12.dp), contentAlignment = Alignment.Center) {
        Surface(Modifier.fillMaxSize().widthIn(max = 1200.dp).heightIn(max = 860.dp),
            shape = RoundedCornerShape(12.dp), color = Paper, contentColor = Ink) {
            Column(content = content)
        }
    }
}

@Composable
private fun ColumnScope.StudioBody(
    panels: List<Pair<BrushOptionGroup, List<BrushOptionDescriptor>>>,
    selected: BrushOptionGroup,
    onSelect: (BrushOptionGroup) -> Unit,
    padPreset: BrushPresetV5,
    padSize: Float?,
    settings: AppSettings,
    rows: androidx.compose.foundation.lazy.LazyListScope.(BrushOptionGroup, List<BrushOptionDescriptor>) -> Unit,
) {
    val language = settings.language
    fun tr(en: String, zh: String) = language.text(en, zh)
    var compactPadOpen by remember { mutableStateOf(false) }
    val active = panels.firstOrNull { it.first == selected } ?: panels.first()
    BoxWithConstraints(Modifier.weight(1f)) {
        // Keep the three-column relationship on a tablet; stack the pad only on a phone.
        val wide = maxWidth >= 720.dp
        // In a short window the pad must not consume the parameter viewport.
        val compactHeight = !wide && maxHeight < 360.dp
        val categoryWidth = when {
            wide -> 168.dp
            maxWidth < 400.dp -> 104.dp
            else -> 124.dp
        }
        Column {
            if (compactHeight) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { compactPadOpen = false }) { Text(tr("Parameters", "参数")) }
                TextButton(onClick = { compactPadOpen = true }) { Text(tr("Drawing pad", "试画板")) }
            }
            if (compactHeight && compactPadOpen) {
                BrushStudioScratchPad(padPreset, padSize, settings, Modifier.fillMaxWidth().weight(1f))
            } else Row(Modifier.weight(1f)) {
                StudioCategories(panels.map { it.first }, active.first, language, onSelect, Modifier.width(categoryWidth))
                VerticalDivider()
                LazyColumn(Modifier.weight(if (wide) .42f else 1f).fillMaxHeight()
                    .semantics { contentDescription = tr("Brush parameters", "笔刷参数") },
                    contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(PropertyRowGap)) {
                    rows(active.first, active.second)
                }
                if (wide) {
                    VerticalDivider()
                    BrushStudioScratchPad(padPreset, padSize, settings, Modifier.weight(.58f).fillMaxHeight())
                }
            }
            if (!wide && !compactHeight) {
                HorizontalDivider()
                BrushStudioScratchPad(padPreset, padSize, settings, Modifier.fillMaxWidth().height(220.dp))
            }
        }
    }
}

@Composable
private fun StudioCategories(
    groups: List<BrushOptionGroup>,
    selected: BrushOptionGroup,
    language: UiLanguage,
    onSelect: (BrushOptionGroup) -> Unit,
    modifier: Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    LazyColumn(modifier.fillMaxHeight().background(Paper)
        .semantics { contentDescription = language.text("Brush categories", "笔刷类别") },
        contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        items(groups, key = { it.name }) { group ->
            val on = group == selected
            Text(group.localizedLabel(language),
                Modifier.fillMaxWidth().clip(shape).background(if (on) Ink else Color.Transparent)
                    .clickable { onSelect(group) }
                    .semantics { this.selected = on }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                fontSize = 13.sp, color = if (on) Paper else Ink, maxLines = 2)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.studioRows(
    group: BrushOptionGroup,
    options: List<BrushOptionDescriptor>,
    preset: BrushPresetV5,
    language: UiLanguage,
    pins: BrushStudioPins,
    size: StudioSizeRow?,
    onOpenSource: (BrushSourceRole, Int) -> Unit,
    onValue: (BrushPresetV5) -> Unit,
) {
    if (group == BrushOptionGroup.BASIC && size != null) item(key = "canvasSize") {
        BrushStudioSizeRow(size.size, size.value, language, size.onValue)
    }
    if (BrushStudioLayout.hasSources(group)) item(key = "sources") {
        if (preset.identity.family == BrushFamily.AIRBRUSH && group == BrushOptionGroup.SOURCES)
            Text(language.text("Airbrush image sources are not supported.", "喷枪暂不支持图片来源。"), fontSize = 13.sp)
        else BrushStudioSources(preset, group, language, onOpen = onOpenSource, onChange = onValue)
    }
    items(BrushStudioLayout.rows(group, options), key = { it.id }) { option ->
        BrushStudioOptionRow(option, preset, language, pins.state(option.id), { pins.set(option.id, it) }, onValue)
    }
}
