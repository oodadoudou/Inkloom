package app.inkloom.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.OwnedBrushPreset
import app.inkloom.brushpresetv5.PresetOwnership
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings

/** What the Studio does with a brush; every save lands on the brush the user sees. */
internal data class BrushStudioSaveActions(
    val onEditInPlace: (ImportedBrush, BrushPresetV5) -> Unit,
    /** Null when the brush is already in its initial state. */
    val onReset: ((ImportedBrush) -> Unit)?,
    val onAddBrush: (ImportedBrush) -> Unit,
    val onDelete: (String) -> Unit,
)

/**
 * The Brush Studio for [brush], saving in place. A factory brush opens as its own in-place record,
 * so Done saves to it under its own name instead of asking for a new one.
 */
@Composable
internal fun BrushStudioHost(brush: ImportedBrush, settings: AppSettings, canvasSize: BrushStudioSize?, actions: BrushStudioSaveActions, onDismiss: () -> Unit) {
    val factoryIds = remember { systemBrushCatalog().mapTo(hashSetOf(), ImportedBrush::id) }
    val owned = remember(brush.id, brush.v5PresetJson) { studioSource(brush, factoryIds) }
    BrushEditorV1Dialog(
        source = owned,
        settings = settings,
        onDismiss = onDismiss,
        onSaveAs = { v5 -> actions.onAddBrush(BrushPresetV5Import.writePreset(brush, v5, BrushFormat.INKLOOM)); onDismiss() },
        // Done without a change leaves the brush, and a factory brush, as they are.
        onSaveInPlace = { v5 -> if (v5 != owned.preset) actions.onEditInPlace(brush, v5); onDismiss() },
        onResetToFactory = actions.onReset?.let { reset -> { reset(brush); onDismiss() } },
        onDelete = {
            if (brush.format != BrushFormat.SYSTEM) actions.onDelete(brush.id)
            onDismiss()
        },
        brush = brush,
        canvasSize = canvasSize,
    )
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
