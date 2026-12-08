package app.inkloom.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.inkloom.brushpresetv5.BrushOptionDescriptors
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.OwnedBrushPreset
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushStudioCategoryStore
import app.inkloom.settings.BrushStudioPadStore
import app.inkloom.settings.text
import app.inkloom.ui.theme.MutedInk
import app.inkloom.ui.theme.Paper

/**
 * The Brush Studio as a palette beside the canvas, as the detail palette: every
 * setting of [brush], saved to it as each gesture ends through [onEdit], so the next stroke on the
 * page draws with it. [canvasSize] is the size the brush draws at, edited live in place of the
 * preset's default (hidden when null).
 */
@Composable
internal fun BrushStudioPanel(
    brush: ImportedBrush,
    settings: AppSettings,
    onEdit: (BrushPresetV5) -> Unit,
    actions: BrushStudioActions,
    modifier: Modifier = Modifier,
    canvasSize: BrushStudioSize? = null,
) {
    val factoryIds = remember { systemBrushCatalog().mapTo(hashSetOf(), ImportedBrush::id) }
    val source = remember(brush.id, brush.v5PresetJson) { runCatching { studioSource(brush, factoryIds) } }
    CompositionLocalProvider(LocalUiLanguage provides settings.language) {
        Box(modifier.background(Paper)) {
            source.fold(
                onSuccess = { StudioPalette(it, brush, settings, onEdit, actions, canvasSize) },
                onFailure = { BrushStudioMessage(it.message ?: settings.language.text("This brush has no settings to edit", "此笔刷没有可编辑的设置"), error = true) },
            )
        }
    }
}

/** The palette's one line when it has no brush to show, or the brush can't be read. */
@Composable
internal fun BrushStudioMessage(text: String, modifier: Modifier = Modifier, error: Boolean = false) {
    Box(modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(text, color = if (error) MaterialTheme.colorScheme.error else MutedInk, fontSize = 13.sp)
    }
}

@Composable
private fun StudioPalette(
    source: OwnedBrushPreset,
    brush: ImportedBrush,
    settings: AppSettings,
    onEdit: (BrushPresetV5) -> Unit,
    actions: BrushStudioActions,
    canvasSize: BrushStudioSize?,
) {
    val context = LocalContext.current
    val language = settings.language
    val sources = remember(source.id) { BrushSourceWorkspace(context) }
    DisposableEffect(sources) { onDispose { sources.close() } }
    val categories = remember(context) { BrushStudioCategoryStore.of(context) }
    val padStore = remember(context) { BrushStudioPadStore.of(context) }
    var padShown by remember { mutableStateOf(padStore.shown()) }
    // The brush as saved; a save comes back as a new brush and starts the next gesture from it.
    val draftState = remember(source.id, source.preset) { mutableStateOf(BrushStudioDraft(source.preset)) }
    val draft by draftState
    val errorState = remember(source.id) { mutableStateOf<String?>(null) }
    val error by errorState
    val latestEdit by rememberUpdatedState(onEdit)
    // Change and finish share this draft: each save starts a new one, and a row holding an older
    // pair would change one draft and save another, dropping the edit.
    val edit = remember(draftState, errorState, sources, language) {
        BrushStudioEdit(
            change = { draftState.value = draftState.value.change(it) },
            finish = {
                draftState.value.pending()?.let { pending ->
                    runCatching { latestEdit(pending) }
                        .onSuccess { sources.retain(pending); draftState.value = draftState.value.savedNow(); errorState.value = null }
                        .onFailure {
                            errorState.value = it.message ?: language.text("Brush could not be saved", "无法保存笔刷")
                            draftState.value = draftState.value.reverted()
                        }
                }
            },
        )
    }
    var sourceRole by remember { mutableStateOf<BrushSourceRole?>(null) }
    var sourceIndex by remember { mutableIntStateOf(0) }
    var liveSize by remember(canvasSize?.value) { mutableFloatStateOf(canvasSize?.value ?: 0f) }
    val preset = draft.current
    val panels = remember(preset) { BrushStudioLayout.panels(BrushOptionDescriptors.productionPanels(preset)) }
    var selectedGroup by remember(source.id) {
        mutableStateOf(BrushStudioLayout.initial(panels.map { it.first }, categories.load(source.id)))
    }
    // A menu asked for a page (Other > Brush pressure settings): show it if this brush has it.
    LaunchedEffect(BrushStudioRequests.group, panels) {
        BrushStudioRequests.group?.takeIf { group -> panels.any { it.first == group } }?.let { selectedGroup = it }
        BrushStudioRequests.group = null
    }
    val pins = rememberBrushStudioPins(brush, preset)
    Column(Modifier.fillMaxSize()) {
        BrushStudioHeader(brush.name, language, actions, padShown) { padShown = it; padStore.setShown(it) }
        error?.let { Text(it, Modifier.fillMaxWidth().padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.error, fontSize = 11.sp) }
        HorizontalDivider()
        BrushStudioBody(
            panels = panels,
            selected = selectedGroup,
            onSelect = { selectedGroup = it; categories.save(source.id, it) },
            pad = BrushStudioPadState(padShown, preset, canvasSize?.let { liveSize }),
            settings = settings,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { group, options ->
            studioRows(group, options, preset, language, pins,
                size = canvasSize?.let { size -> StudioSizeRow(size, liveSize) { liveSize = it; size.onValue(it) } },
                onOpenSource = { role, index -> sourceIndex = index; sourceRole = role },
                edit = edit)
        }
    }
    sourceRole?.let { role -> BrushSourceEditor(preset, role, sources, language,
        onDismiss = { sourceRole = null }, onApply = { edit.set(it); sourceRole = null }, initialIndex = sourceIndex) }
}

/** A page of the brush detail palette that a menu asks to open on; the palette shows it and clears the request. */
internal object BrushStudioRequests {
    var group by mutableStateOf<app.inkloom.brushpresetv5.BrushOptionGroup?>(null)
}
