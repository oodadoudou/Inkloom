package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.importer.BrushRoleClassifier
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BrushUsageState

/** The saved drawing brush and the tool it was used with, when it is not already the active one. */
internal fun persistentBrushToRestore(
    activeBrushId: String?,
    settings: AppSettings,
    availableBrushes: List<ImportedBrush>,
    brushUsage: BrushUsageState,
): Pair<ImportedBrush, EditorTool>? {
    val persistent = settings.persistentBrushPresetId
    if (activeBrushId == persistent) return null
    val restored = availableBrushes.firstOrNull {
        (it.id == persistent || it.id == BrushInPlaceEdit.recordId(persistent)) && !it.hidden
    } ?: return null
    val restoredTool = when {
        settings.persistentDrawingTool == EditorTool.ERASER && brushUsage.eraserUsesPaintTip &&
            restored.id == brushUsage.lastEraserBrushId -> EditorTool.ERASER
        settings.persistentDrawingTool == EditorTool.SMUDGE && brushUsage.smudgeUsesPaintTip &&
            restored.id == brushUsage.lastSmudgeBrushId -> EditorTool.SMUDGE
        else -> BrushRoleClassifier.editorTool(restored)
    }
    return restored to restoredTool
}
