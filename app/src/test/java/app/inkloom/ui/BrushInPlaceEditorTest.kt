package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.importer.BrushInitialStates
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.*
import org.junit.Test

class BrushInPlaceEditorTest {
    private class Snapshots : BrushInitialStates {
        val saved = linkedMapOf<String, ImportedBrush>()
        override fun initial(brushId: String) = saved[brushId]
        override fun save(brush: ImportedBrush) { saved[brush.id] = brush }
        override fun forget(brushId: String) { saved -= brushId }
    }

    private val factory = SystemBrushCatalog.brushes
    private val gPen = factory.first { it.id == "system-g-pen" }
    private fun withFlow(brush: ImportedBrush, flow: Float) = BrushPresetV5Import.requirePreset(brush).let { it.copy(deposition = it.deposition.copy(flow = flow)) }

    @Test fun aFactoryEditKeepsNoSnapshotAndResetDeletesTheRecord() {
        val snapshots = Snapshots()
        val editor = BrushInPlaceEditor(snapshots, versions = null) { factory }
        val edited = editor.edit(emptyList(), gPen, withFlow(gPen, .3f))
        assertTrue(snapshots.saved.isEmpty())
        assertTrue(editor.canReset(edited.brushes, edited.active))
        assertTrue(editor.canReset(edited.brushes, gPen))
        val reset = editor.reset(edited.brushes, edited.active)
        assertTrue(reset.brushes.isEmpty())
        assertEquals(gPen.id, reset.active.id)
    }

    @Test fun aUserBrushKeepsItsStateBeforeTheFirstEditAsInitial() {
        val snapshots = Snapshots()
        val editor = BrushInPlaceEditor(snapshots, versions = null) { factory }
        val mine = BrushPresetV5Import.writePreset(gPen.copy(id = "mine", format = BrushFormat.INKLOOM, derivedFromFactoryId = null),
            BrushPresetV5Import.requirePreset(gPen).let { it.copy(identity = it.identity.copy(id = "mine", name = "Mine")) })
        assertFalse(editor.canReset(listOf(mine), mine))
        val once = editor.edit(listOf(mine), mine, withFlow(mine, .4f))
        val twice = editor.edit(once.brushes, once.active, withFlow(once.active, .2f))
        assertEquals(mine, snapshots.initial("mine"))
        assertEquals("Only the first edit keeps a snapshot", 1, editor.initialRevision)
        val reset = editor.reset(twice.brushes, twice.active)
        assertEquals(BrushPresetV5Import.requirePreset(gPen).deposition.flow, BrushPresetV5Import.requirePreset(reset.active).deposition.flow, 1e-4f)
        assertEquals("Mine", reset.active.name)

        editor.saveAsInitial(twice.active)
        assertEquals(twice.active, snapshots.initial("mine"))
        assertFalse(editor.canReset(twice.brushes, twice.active))
    }

    @Test fun anInPlaceRecordStandsForItsFactory() {
        val editor = BrushInPlaceEditor(Snapshots(), versions = null) { factory }
        val record = editor.edit(emptyList(), gPen, withFlow(gPen, .3f)).active
        assertEquals(BrushInPlaceEdit.recordId(gPen.id), record.id)
        val again = editor.edit(listOf(record), record, withFlow(record, .25f))
        assertEquals(listOf(record.id), again.brushes.map { it.id })
    }
}
