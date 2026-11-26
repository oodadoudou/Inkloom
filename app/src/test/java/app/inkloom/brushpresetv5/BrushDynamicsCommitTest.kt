package app.inkloom.brushpresetv5

import app.inkloom.model.BrushFormat
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test

class BrushDynamicsCommitTest {
    private val factory get() = SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }
    private val size get() = BrushDynamicsChannels.channel("size")!!
    private val hard = EditorCurves.controlPoints(PressureCurveShape.HARD)

    private fun hardCurve(preset: BrushPresetV5) = BrushDynamicsChannels.withShape(preset, size, PressureCurveShape.HARD)

    @Test fun liveKeepsTheBrushIdentityAndFormat() {
        val edited = hardCurve(BrushPresetV5Import.requirePreset(factory))
        val live = BrushDynamicsCommit.live(factory, edited)
        assertEquals(factory.id, live.id)
        assertEquals(BrushFormat.SYSTEM, live.format)
        assertEquals(hard, BrushPresetV5Import.requirePreset(live).dynamics.pressure.widthCurve)
        assertEquals(hard, live.sizePressureCurve)
    }

    @Test fun anUnchangedEditSavesNothing() {
        assertSame(factory, BrushDynamicsCommit.commit(factory, BrushPresetV5Import.requirePreset(factory), "x"))
    }

    @Test fun aFactoryEditSavesOneUserCopy() {
        val original = BrushPresetV5Import.requirePreset(factory)
        val saved = BrushDynamicsCommit.commit(factory, hardCurve(original), "HB Pencil - Modified")
        val preset = BrushPresetV5Import.requirePreset(saved)
        assertNotEquals(factory.id, saved.id)
        assertEquals(BrushFormat.INKLOOM, saved.format)
        assertEquals(factory.id, saved.derivedFromFactoryId)
        assertEquals("HB Pencil - Modified", saved.name)
        assertEquals(hard, preset.dynamics.pressure.widthCurve)
        assertEquals(original.identity.renderBrushId, preset.identity.renderBrushId)
        assertEquals(original.renderSeed, preset.renderSeed)
        assertEquals(original, BrushPresetV5Import.requirePreset(factory))
    }

    @Test fun aUserEditSavesInPlaceWithANewRevision() {
        val user = BrushDynamicsCommit.commit(factory, hardCurve(BrushPresetV5Import.requirePreset(factory)), "Mine")
        val before = BrushPresetV5Import.requirePreset(user)
        val saved = BrushDynamicsCommit.commit(user, BrushDynamicsChannels.withMinimum(before, size, .1f), "ignored")
        val after = BrushPresetV5Import.requirePreset(saved)
        assertEquals(user.id, saved.id)
        assertEquals("Mine", saved.name)
        assertEquals(before.identity.version + 1, after.identity.version)
        assertEquals(.1f, after.dynamics.pressure.widthMinimum, 0f)
        assertEquals(.1f, saved.sizePressureMinimum, 0f)
        assertEquals(hard, after.dynamics.pressure.widthCurve)
    }

    @Test fun aSessionKeepsItsSourceUntilTheBrushChanges() {
        val original = BrushPresetV5Import.requirePreset(factory)
        val first = BrushDynamicsSession.next(null, factory, hardCurve(original))
        val second = BrushDynamicsSession.next(first, first.live, BrushDynamicsChannels.withMinimum(first.edited, size, .05f))
        assertSame(factory, second.source)
        assertEquals(.05f, BrushPresetV5Import.requirePreset(second.live).dynamics.pressure.widthMinimum, 0f)
        val pen = SystemBrushCatalog.brushes.first { it.id == "system-g-pen" }
        assertSame(pen, BrushDynamicsSession.next(second, pen, BrushPresetV5Import.requirePreset(pen)).source)
        assertEquals(hard, BrushPresetV5Import.requirePreset(second.commit("Copy")).dynamics.pressure.widthCurve)
    }
}
