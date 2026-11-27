package app.inkloom.ui

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.InPlaceResult
import app.inkloom.brushpresetv5.OwnedBrushPreset
import app.inkloom.brushpresetv5.PresetOwnership
import app.inkloom.importer.BrushVersionHistoryStore
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.text

/** What the Studio palette does to the library beyond editing the brush in place. */
internal class BrushStudioLibraryActions(
    /** Shows an in-place edit or reset: the library, and the live brush when it was the one changed. */
    val onResult: (ImportedBrush, InPlaceResult) -> Unit,
    /** A copy beside the brush, made the current brush so the palette edits it at once. */
    val onDuplicate: (ImportedBrush) -> Unit,
    /** A version restored from history, to show in the library and on the canvas. */
    val onRestored: (ImportedBrush) -> Unit,
    val onDelete: (String) -> Unit,
)

/**
 * The Studio palette for the current [brush], saving every gesture in place through [editor], so
 * the canvas draws with it while the palette stays open. Reset and version history undo edits.
 */
@Composable
internal fun BrushStudioHost(
    brush: ImportedBrush?,
    brushes: List<ImportedBrush>,
    editor: BrushInPlaceEditor,
    settings: AppSettings,
    canvasSize: BrushStudioSize?,
    actions: BrushStudioLibraryActions,
    modifier: Modifier = Modifier,
) {
    val language = settings.language
    if (brush == null) {
        BrushStudioMessage(language.text("No brush", "没有笔刷"), modifier = modifier)
        return
    }
    val context = LocalContext.current
    val versions = remember(context) { BrushVersionHistoryStore(context) }
    var historyOpen by remember(brush.id) { mutableStateOf(false) }
    val resettable = remember(brush.id, brush.v5PresetJson, brushes, editor.initialRevision) { editor.canReset(brushes, brush) }
    val own = brush.format != BrushFormat.SYSTEM
    BrushStudioPanel(
        brush = brush,
        settings = settings,
        onEdit = { preset -> actions.onResult(brush, editor.edit(brushes, brush, preset)) },
        actions = BrushStudioActions(
            onReset = if (resettable) ({
                runCatching { editor.reset(brushes, brush) }.onSuccess { actions.onResult(brush, it) }
                    .onFailure { Toast.makeText(context, it.message ?: "Reset failed", Toast.LENGTH_LONG).show() }
            }) else null,
            onDuplicate = { actions.onDuplicate(brush) },
            onSaveAsInitial = if (own) ({ editor.saveAsInitial(brush) }) else null,
            onHistory = if (own) ({ historyOpen = true }) else null,
            // An edited factory brush goes back with Reset; only the user's own brushes are deleted.
            onDelete = if (own && !BrushInPlaceEdit.isInPlaceRecord(brush)) ({ actions.onDelete(brush.id) }) else null,
        ),
        modifier = modifier,
        canvasSize = canvasSize,
    )
    if (historyOpen) {
        var listed by remember(brush.id) { mutableStateOf(versions.versions(brush.id)) }
        BrushVersionHistoryDialog(
            brush = brush,
            versions = listed,
            onDismiss = { historyOpen = false },
            onRestore = { version ->
                versions.record(brush)
                actions.onRestored(versions.restore(brush, version))
                historyOpen = false
            },
            onDelete = { version -> versions.delete(version.versionId); listed = versions.versions(brush.id) },
        )
    }
}

/** The Studio's source: a factory brush as the user record it will become, a user brush as itself. */
internal fun studioSource(brush: ImportedBrush, factoryIds: Set<String>): OwnedBrushPreset {
    val preset = BrushPresetV5Import.requirePreset(brush)
    if (brush.format == BrushFormat.SYSTEM) {
        val id = BrushInPlaceEdit.recordId(brush.id)
        return OwnedBrushPreset(preset.copy(identity = preset.identity.copy(id = id)), PresetOwnership.User(id, brush.id))
    }
    val factoryId = brush.derivedFromFactoryId ?: brush.renderBrushId?.takeIf { it in factoryIds }
    return OwnedBrushPreset(preset, PresetOwnership.User(userId = brush.id, derivedFromFactoryId = factoryId))
}
