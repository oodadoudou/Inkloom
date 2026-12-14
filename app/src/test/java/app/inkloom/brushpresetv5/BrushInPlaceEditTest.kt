package app.inkloom.brushpresetv5

import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.BrushUsageState
import org.junit.Assert.*
import org.junit.Test

class BrushInPlaceEditTest {
    private val factory = SystemBrushCatalog.brushes
    private val gPen = factory.first { it.id == "system-g-pen" }

    private fun penGroup(stored: List<ImportedBrush>) = BrushInPlaceEdit.visible(factory, stored).filter { it.groupName == "Pen" }

    /** One stabilization drag in Tool Settings: a session on the brush the user sees, saved in place. */
    private fun stabilize(stored: List<ImportedBrush>, value: Float): List<ImportedBrush> {
        val shown = penGroup(stored).first { it.name == gPen.name }
        val preset = QuickBrushEditSession.start(shown, listOf("smoothing")).change("smoothing", value).current
        return BrushInPlaceEdit.apply(stored, shown, preset).brushes
    }

    @Test fun threeStabilizationChangesOnGPenLeaveOneGPenInItsPlace() {
        val slot = penGroup(emptyList()).indexOfFirst { it.id == gPen.id }
        var stored = emptyList<ImportedBrush>()
        listOf(.2f, .45f, .7f).forEach { stored = stabilize(stored, it) }

        val pen = penGroup(stored)
        assertEquals(1, pen.count { it.name == gPen.name })
        assertEquals(slot, pen.indexOfFirst { it.name == gPen.name })
        assertEquals(factory.count { it.groupName == "Pen" }, pen.size)
        assertTrue(BrushInPlaceEdit.visible(factory, stored).none { it.name.contains("Modified") })
        assertTrue(BrushInPlaceEdit.catalog(factory, stored).first { it.id == gPen.id }.hidden)
        val record = stored.single()
        assertEquals(BrushInPlaceEdit.recordId(gPen.id), record.id)
        assertEquals(gPen.id, record.derivedFromFactoryId)
        assertEquals(.7f, BrushPresetV5Import.requirePreset(record).stroke!!.smoothing, 1e-4f)
        assertEquals(BrushPresetV5Import.requirePreset(gPen).identity.version + 3, BrushPresetV5Import.requirePreset(record).identity.version)

        val reset = BrushInPlaceEdit.resetToInitial(stored, record, factory)
        assertTrue(reset.brushes.isEmpty())
        assertEquals(gPen, reset.active)
        assertFalse(BrushInPlaceEdit.catalog(factory, reset.brushes).first { it.id == gPen.id }.hidden)
        assertEquals(gPen.id, penGroup(reset.brushes)[slot].id)
    }

    @Test fun antiAliasingIsSavedInPlaceLikeAnyOtherSetting() {
        val strong = BrushInPlaceEdit.withAntiAlias(emptyList(), gPen, app.inkloom.document.BrushAntiAlias.STRONG)
        val record = strong.brushes.single()
        assertEquals(BrushInPlaceEdit.recordId(gPen.id), record.id)
        assertEquals(app.inkloom.document.BrushAntiAlias.STRONG, record.antiAliasMode)
        assertEquals(record, strong.active)
        assertEquals(BrushPresetV5Import.requirePreset(gPen).identity.version + 1, BrushPresetV5Import.requirePreset(record).identity.version)
        val none = BrushInPlaceEdit.withAntiAlias(strong.brushes, gPen, 9)
        assertEquals("out of range is clamped", app.inkloom.document.BrushAntiAlias.STRONG, none.active.antiAliasMode)
        val off = BrushInPlaceEdit.withAntiAlias(none.brushes, gPen, app.inkloom.document.BrushAntiAlias.NONE)
        assertEquals(1, off.brushes.size)
        assertEquals(app.inkloom.document.BrushAntiAlias.NONE, off.active.antiAliasMode)
    }

    @Test fun anEditKeepsRenderIdentitySeedNameAndToolBinding() {
        val preset = BrushPresetV5Import.requirePreset(gPen)
        val record = BrushInPlaceEdit.apply(emptyList(), gPen, preset.copy(deposition = preset.deposition.copy(flow = .4f))).active
        val saved = BrushPresetV5Import.requirePreset(record)
        assertEquals(BrushFormat.INKLOOM, record.format)
        assertEquals(gPen.name, record.name)
        assertEquals(gPen.groupName, record.groupName)
        assertEquals(gPen.toolBinding, record.toolBinding)
        assertEquals(record.id, saved.identity.id)
        assertEquals(preset.identity.renderBrushId, saved.identity.renderBrushId)
        assertEquals(preset.renderSeed, saved.renderSeed)
        assertEquals(preset, BrushPresetV5Import.requirePreset(gPen))
    }

    @Test fun aUserBrushIsEditedWhereItIsAndResetToItsSnapshot() {
        val modified = QuickBrushEditSession.start(gPen, listOf("flow")).change("flow", .5f).commit()
            .copy(id = "user-legacy", name = "G Pen - Modified", groupName = "Mine", sortOrder = 3)
            .let { BrushPresetV5Import.writePreset(it, BrushPresetV5Import.requirePreset(it).let { p -> p.copy(identity = p.identity.copy(id = "user-legacy", name = "G Pen - Modified")) }) }
        val other = factory.first { it.id == "system-monoline" }.copy(id = "other", format = BrushFormat.INKLOOM)
        val stored = listOf(modified, other)
        val initial = BrushInPlaceEdit.saveAsInitial(modified)
        val preset = BrushPresetV5Import.requirePreset(modified)
        val edited = BrushInPlaceEdit.apply(stored, modified, preset.copy(deposition = preset.deposition.copy(flow = .1f)))
        assertEquals(listOf("user-legacy", "other"), edited.brushes.map { it.id })
        assertEquals("G Pen - Modified", edited.active.name)
        assertEquals(3, edited.active.sortOrder)
        assertTrue(BrushInPlaceEdit.canReset(edited.brushes, edited.active, initial))

        val reset = BrushInPlaceEdit.resetToInitial(edited.brushes, edited.active, factory, initial)
        assertEquals(listOf("user-legacy", "other"), reset.brushes.map { it.id })
        assertEquals(.5f, BrushPresetV5Import.requirePreset(reset.active).deposition.flow, 1e-4f)
        assertEquals(BrushPresetV5Import.requirePreset(edited.active).identity.version + 1,
            BrushPresetV5Import.requirePreset(reset.active).identity.version)
        assertFalse(BrushInPlaceEdit.canReset(reset.brushes, reset.active, initial))
    }

    @Test fun legacyModifiedCopiesStayVisibleBesideTheirFactory() {
        val legacy = QuickBrushEditSession.start(gPen, listOf("flow")).change("flow", .5f).commit()
            .let { it.copy(id = "user-123", name = "G Pen - Modified") }
        val shown = BrushInPlaceEdit.visible(factory, listOf(legacy))
        assertTrue(shown.any { it.id == gPen.id })
        assertTrue(shown.any { it.id == "user-123" })
        assertFalse(BrushInPlaceEdit.isInPlaceRecord(legacy))
        // Never edited in place, it has no snapshot: Reset gives it the factory's settings, keeping its name.
        assertTrue(BrushInPlaceEdit.canReset(listOf(legacy), legacy, null))
        val reset = BrushInPlaceEdit.resetToInitial(listOf(legacy), legacy, factory)
        assertEquals(listOf("user-123"), reset.brushes.map { it.id })
        assertEquals("G Pen - Modified", reset.active.name)
        assertEquals(BrushPresetV5Import.requirePreset(gPen).deposition.flow, BrushPresetV5Import.requirePreset(reset.active).deposition.flow, 1e-4f)
    }

    @Test fun aFactoryWithNothingToResetIsLeftAlone() {
        val result = BrushInPlaceEdit.resetToInitial(emptyList(), gPen, factory)
        assertSame(gPen, result.active)
        assertFalse(BrushInPlaceEdit.canReset(emptyList(), gPen, null))
        assertThrows(IllegalArgumentException::class.java) { BrushInPlaceEdit.saveAsInitial(gPen) }
    }

    @Test fun recordIdsMapBackToTheirFactory() {
        assertEquals(gPen.id, BrushInPlaceEdit.factoryIdOf(BrushInPlaceEdit.recordId(gPen.id)))
        assertEquals(gPen.id, BrushInPlaceEdit.visibleId(BrushInPlaceEdit.recordId(gPen.id)))
        assertNull(BrushInPlaceEdit.factoryIdOf("user-123"))
        assertEquals("user-123", BrushInPlaceEdit.visibleId("user-123"))
    }

    @Test fun usageReferencesFollowTheBrushIntoItsRecord() {
        val record = BrushInPlaceEdit.recordId(gPen.id)
        val usage = BrushUsageState(recentIds = listOf("a", gPen.id), pinnedIds = listOf(gPen.id),
            categoryPins = mapOf("Pen" to listOf(gPen.id)), lastPaintBrushId = gPen.id)
        val moved = usage.replacingId(gPen.id, record)
        assertEquals(listOf("a", record), moved.recentIds)
        assertEquals(listOf(record), moved.pinnedIds)
        assertEquals(listOf(record), moved.categoryPins["Pen"])
        assertEquals(record, moved.lastPaintBrushId)
        assertEquals(usage, moved.replacingId(record, gPen.id))
    }

    @Test fun aLaceEditedBeforeDecorationWasSplitListsUnderClothing() {
        val lace = factory.first { it.id == "system-decoration-lace" }
        val record = BrushInPlaceEdit.withAntiAlias(emptyList(), lace, app.inkloom.document.BrushAntiAlias.WEAK).active
        val old = record.copy(groupName = "Decoration")
        val moved = BrushInPlaceEdit.followFactoryGroups(listOf(old), factory).single()
        assertEquals("Clothing", moved.groupName)
        assertEquals(old.v5PresetJson, moved.v5PresetJson)
    }

    @Test fun editsSavedBeforeThePaintToolMixLikeTheirFactoryBrush() {
        val brush = factory.first { it.id == "system-everyday-brush" }
        val record = BrushInPlaceEdit.withAntiAlias(emptyList(), brush, app.inkloom.document.BrushAntiAlias.WEAK).active
        val preset = BrushPresetV5Import.requirePreset(record)
        val old = record.copy(v5PresetJson = BrushPresetV5Codec.encode(preset.copy(wetMix = preset.wetMix!!.copy(paintTool = null))))
        val watercolor = factory.first { it.id == "system-everyday-watercolor" }
        val unrelated = BrushInPlaceEdit.withAntiAlias(emptyList(), watercolor, app.inkloom.document.BrushAntiAlias.WEAK).active

        val (followed, kept) = BrushInPlaceEdit.followFactoryPaintTool(listOf(old, unrelated), factory)
        val after = BrushPresetV5Import.requirePreset(followed)
        assertEquals(app.inkloom.document.PaintTool.BRUSH, after.wetMix!!.paintTool)
        assertEquals(preset.identity.version + 1, after.identity.version)
        assertEquals(unrelated, kept)
        assertEquals(listOf(followed), BrushInPlaceEdit.followFactoryPaintTool(listOf(followed), factory))
    }
}
