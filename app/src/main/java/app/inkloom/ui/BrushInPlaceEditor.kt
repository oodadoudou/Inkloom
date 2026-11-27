package app.inkloom.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5
import app.inkloom.brushpresetv5.InPlaceResult
import app.inkloom.importer.BrushInitialStates
import app.inkloom.importer.BrushLock
import app.inkloom.importer.BrushLocks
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
    private val locks: BrushLocks? = null,
    private val factory: () -> List<ImportedBrush> = ::systemBrushCatalog,
) {
    companion object {
        fun of(context: android.content.Context) = BrushInPlaceEditor(app.inkloom.importer.BrushInitialStateStore(context),
            BrushVersionHistoryStore(context), locks = app.inkloom.importer.BrushLockStore(context))
    }

    /** Goes up whenever an initial state is saved, so whether Reset applies is read again. */
    var initialRevision by mutableIntStateOf(0)
        private set

    /** Goes up whenever a brush is locked or unlocked. */
    var lockRevision by mutableIntStateOf(0)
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

    /** Dual brush on or off in place; null when [target] has no dual brush or it already is. */
    fun dualBrush(brushes: List<ImportedBrush>, target: ImportedBrush, on: Boolean): InPlaceResult? {
        val result = BrushInPlaceEdit.withDualBrush(brushes, target, on) ?: return null
        if (target.format != BrushFormat.SYSTEM) {
            versions?.record(target)
            if (!BrushInPlaceEdit.isInPlaceRecord(target) && initialStates.initial(target.id) == null) save(target)
        }
        return result
    }

    fun isLocked(target: ImportedBrush): Boolean = locks?.isLocked(BrushInPlaceEdit.visibleId(target.id)) == true

    /** Locks [target] at its current settings, [size] and [opacity]; unlocking keeps whatever it has now. */
    fun setLocked(target: ImportedBrush, on: Boolean, size: Float, opacity: Float) {
        val store = locks ?: return
        val id = BrushInPlaceEdit.visibleId(target.id)
        if (on) store.save(id, BrushLock(target.takeIf { it.format != BrushFormat.SYSTEM }, size, opacity)) else store.forget(id)
        lockRevision++
    }

    /**
     * Leaving [target] while it is locked: its lock-time settings (the library change, null when there
     * is none) and its lock, whose size and opacity the caller puts back. Null when it is not locked.
     */
    fun leave(brushes: List<ImportedBrush>, target: ImportedBrush): Pair<InPlaceResult?, BrushLock>? {
        val id = BrushInPlaceEdit.visibleId(target.id)
        val lock = locks?.lock(id) ?: return null
        return BrushInPlaceEdit.restoreLocked(brushes, id, lock.snapshot, factory()) to lock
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
