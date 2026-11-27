package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.InPlaceResult
import app.inkloom.importer.BrushInitialStates
import app.inkloom.importer.BrushVersionHistoryStore
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush

/**
 * The editor's side of edit in place: each committed change keeps the previous settings in version
 * history, and a user brush's first in-place change keeps its state before it as the initial one.
 * The caller shows the returned library and brush.
 */
internal class BrushInPlaceEditor(
    private val initialStates: BrushInitialStates,
    private val versions: BrushVersionHistoryStore?,
    private val factory: () -> List<ImportedBrush> = ::systemBrushCatalog,
) {
    /** Goes up whenever an initial state is saved, so whether Reset applies is read again. */
    var initialRevision by mutableIntStateOf(0)
        private set

    fun edit(brushes: List<ImportedBrush>, target: ImportedBrush, preset: BrushPresetV5): InPlaceResult {
        if (target.format != BrushFormat.SYSTEM) {
            versions?.record(target)
            if (!BrushInPlaceEdit.isInPlaceRecord(target) && initialStates.initial(target.id) == null) save(target)
        }
        return BrushInPlaceEdit.apply(brushes, target, preset)
    }

    fun antiAlias(brushes: List<ImportedBrush>, target: ImportedBrush, mode: Int): InPlaceResult {
        if (target.format != BrushFormat.SYSTEM) {
            versions?.record(target)
            if (!BrushInPlaceEdit.isInPlaceRecord(target) && initialStates.initial(target.id) == null) save(target)
        }
        return BrushInPlaceEdit.withAntiAlias(brushes, target, mode)
    }

    fun reset(brushes: List<ImportedBrush>, target: ImportedBrush): InPlaceResult {
        val record = record(brushes, target)
        if (record != null) versions?.record(record)
        return BrushInPlaceEdit.resetToInitial(brushes, target, factory(), record?.let { initialStates.initial(it.id) })
    }

    fun canReset(brushes: List<ImportedBrush>, target: ImportedBrush): Boolean =
        BrushInPlaceEdit.canReset(brushes, target, record(brushes, target)?.let { initialStates.initial(it.id) })

    /** Registers [target]'s current settings as the ones Reset returns to. */
    fun saveAsInitial(target: ImportedBrush) {
        if (target.format != BrushFormat.SYSTEM) save(BrushInPlaceEdit.saveAsInitial(target))
    }

    private fun save(brush: ImportedBrush) {
        initialStates.save(brush)
        initialRevision++
    }

    private fun record(brushes: List<ImportedBrush>, target: ImportedBrush): ImportedBrush? =
        if (target.format == BrushFormat.SYSTEM) brushes.firstOrNull { it.id == BrushInPlaceEdit.recordId(target.id) } else target
}
