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

    private class Locks : app.inkloom.importer.BrushLocks {
        val saved = linkedMapOf<String, app.inkloom.importer.BrushLock>()
        override fun isLocked(visibleId: String) = visibleId in saved
        override fun lock(visibleId: String) = saved[visibleId]
        override fun save(visibleId: String, lock: app.inkloom.importer.BrushLock) { saved[visibleId] = lock }
        override fun forget(visibleId: String) { saved -= visibleId }
    }

    private fun mine(dual: app.inkloom.brushpresetv5.DualBrushSettings? = null) = BrushPresetV5Import.writePreset(
        gPen.copy(id = "mine", name = "Mine", format = BrushFormat.INKLOOM, derivedFromFactoryId = null),
        BrushPresetV5Import.requirePreset(gPen).let { it.copy(identity = it.identity.copy(id = "mine", name = "Mine"), dual = dual) })

    private fun flowOf(brush: ImportedBrush) = BrushPresetV5Import.requirePreset(brush).deposition.flow

    @Test fun leavingALockedFactoryBrushDropsTheEditsMadeWhileLocked() {
        val editor = BrushInPlaceEditor(Snapshots(), versions = null, factory = { factory }, locks = Locks())
        editor.setLocked(gPen, on = true, size = 12f, opacity = .8f)
        val edited = editor.edit(emptyList(), gPen, withFlow(gPen, .3f))
        assertTrue("the record is the same locked brush", editor.isLocked(edited.active))
        val (back, lock) = requireNotNull(editor.leave(edited.brushes, edited.active))
        assertTrue(requireNotNull(back).brushes.isEmpty())
        assertEquals(gPen.id, back.active.id)
        assertEquals(12f, lock.size, 0f)
        assertEquals(.8f, lock.opacity, 0f)
    }

    @Test fun leavingALockedUserBrushRestoresItsSettingsInItsPlace() {
        val editor = BrushInPlaceEditor(Snapshots(), versions = null, factory = { factory }, locks = Locks())
        val brush = mine()
        val before = flowOf(brush)
        editor.setLocked(brush, on = true, size = 5f, opacity = 1f)
        val edited = editor.edit(listOf(brush), brush, withFlow(brush, .2f))
        val back = requireNotNull(requireNotNull(editor.leave(edited.brushes, edited.active)).first)
        assertEquals(listOf("mine"), back.brushes.map { it.id })
        assertEquals(before, flowOf(back.active), 1e-5f)
        assertTrue("a new revision, so no compiled program is reused",
            BrushPresetV5Import.requirePreset(back.active).identity.version > BrushPresetV5Import.requirePreset(edited.active).identity.version)
        assertNull("nothing to restore the second time", editor.leave(back.brushes, back.active)!!.first)

        editor.setLocked(back.active, on = false, size = 5f, opacity = 1f)
        val kept = editor.edit(back.brushes, back.active, withFlow(back.active, .6f))
        assertNull("an unlocked brush keeps its changes", editor.leave(kept.brushes, kept.active))
    }

    @Test fun dualBrushOffDrawsWithTheMainTipAndKeepsItsSettings() {
        val editor = BrushInPlaceEditor(Snapshots(), versions = null) { factory }
        val dual = app.inkloom.brushpresetv5.DualBrushSettings(listOf("dual.png"), sizeScale = 1.7f)
        val brush = mine(dual)
        assertNull("no dual brush, no switch", editor.dualBrush(listOf(mine()), mine(), on = false))
        val off = requireNotNull(editor.dualBrush(listOf(brush), brush, on = false))
        val offPreset = BrushPresetV5Import.requirePreset(off.active)
        assertNull(app.inkloom.brushpresetv5.CompiledBrushProgramV5.compile(offPreset).dual)
        assertEquals(1.7f, offPreset.dual!!.sizeScale, 0f)
        val on = requireNotNull(editor.dualBrush(off.brushes, off.active, on = true))
        assertEquals(dual, app.inkloom.brushpresetv5.CompiledBrushProgramV5.compile(BrushPresetV5Import.requirePreset(on.active)).dual)
    }
}
