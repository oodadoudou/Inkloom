package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushFamily
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.model.SystemBrushCatalog
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPropertyPinStoreTest {
    private class MemoryRecord(var value: String? = null) : BrushPinRecord {
        var writes = 0
        override fun read(): String? = value
        override fun write(value: String) { this.value = value; writes++ }
    }

    private val pen = SystemBrushCatalog.brushes.first { it.id == "system-g-pen" }
    private val penPreset = BrushPresetV5Import.requirePreset(pen)
    private val pencil = SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }
    private val pencilPreset = BrushPresetV5Import.requirePreset(pencil)

    @Test fun aPenShowsTheDefaultPinsItOffers() {
        val store = PreferenceBrushPropertyPinStore(MemoryRecord())
        val offered = penPreset.pinnableOptionIds()
        val pinned = store.pinned(pen, penPreset)
        assertEquals(DefaultBrushPins.filter { it in offered }, pinned)
        assertEquals(listOf("smoothing", "flow"), pinned.take(2))
        assertFalse(pinned.any { it in UnpinnableBrushOptions })
    }

    @Test fun aFamilyDefaultAppliesWhenTheBrushHasNoChoice() {
        val store = PreferenceBrushPropertyPinStore(MemoryRecord())
        assertEquals(BrushFamily.PENCIL, pencilPreset.identity.family)
        assertEquals(listOf("smoothing", "flow", "hardness", "paperGrainDensity"), store.pinned(pencil, pencilPreset))
    }

    @Test fun togglingOnAndOffKeepsTheOrder() {
        val store = PreferenceBrushPropertyPinStore(MemoryRecord())
        store.toggle(pencil, "flow", false)
        assertEquals(listOf("smoothing", "hardness", "paperGrainDensity"), store.pinned(pencil, pencilPreset))
        store.toggle(pencil, "spacing", true)
        store.toggle(pencil, "flow", true)
        assertEquals(listOf("smoothing", "hardness", "paperGrainDensity", "spacing", "flow"), store.pinned(pencil, pencilPreset))
        store.toggle(pencil, "hardness", false)
        assertEquals(listOf("smoothing", "paperGrainDensity", "spacing", "flow"), store.pinned(pencil, pencilPreset))
    }

    @Test fun repeatedTogglesAndSizeAndOpacityChangeNothing() {
        val record = MemoryRecord()
        val store = PreferenceBrushPropertyPinStore(record)
        store.toggle(pencil, "smoothing", true)
        store.toggle(pencil, "rotation", false)
        store.toggle(pencil, "size", true)
        store.toggle(pencil, "opacity", false)
        assertEquals(0, record.writes)
        assertEquals(FamilyDefaultBrushPins.getValue(BrushFamily.PENCIL), store.pinned(pencil, pencilPreset))
    }

    @Test fun unknownAndUnsupportedIdsAreFilteredOut() {
        val offered = penPreset.pinnableOptionIds()
        val unsupported = pencilPreset.pinnableOptionIds().first { it !in offered }
        val pins = BrushPropertyPins(byBrush = mapOf(pen.id to listOf("missing-option", "flow", unsupported, "size", "flow", "smoothing")))
        val store = PreferenceBrushPropertyPinStore(MemoryRecord(BrushPropertyPins.encode(pins)))
        assertEquals(listOf("flow", "smoothing"), store.pinned(pen, penPreset))
    }

    @Test fun aBrushListOverridesItsFamilyList() {
        val store = PreferenceBrushPropertyPinStore(MemoryRecord())
        store.setFamily(BrushFamily.PENCIL, listOf("hardness", "size", "flow"))
        assertEquals(listOf("hardness", "flow"), store.pinned(pencil, pencilPreset))
        store.toggle(pencil, "smoothing", true)
        assertEquals(listOf("hardness", "flow", "smoothing"), store.pinned(pencil, pencilPreset))
        val otherPencil = SystemBrushCatalog.brushes.first { it.id == "system-6b-pencil" }
        val otherPreset = BrushPresetV5Import.requirePreset(otherPencil)
        assertEquals(BrushFamily.PENCIL, otherPreset.identity.family)
        assertEquals(listOf("hardness", "flow").filter { it in otherPreset.pinnableOptionIds() }, store.pinned(otherPencil, otherPreset))
    }

    @Test fun aUserBrushMadeFromAFactoryBrushKeepsItsPinsUntilItHasItsOwn() {
        val store = PreferenceBrushPropertyPinStore(MemoryRecord())
        store.toggle(pencil, "flow", false)
        val user = pencil.copy(id = "user-pencil", derivedFromFactoryId = pencil.id)
        val userPreset = pencilPreset.copy(identity = pencilPreset.identity.copy(id = user.id))
        assertEquals(listOf("smoothing", "hardness", "paperGrainDensity"), store.pinned(user, userPreset))
        store.toggle(user, "flow", true)
        assertEquals(listOf("smoothing", "hardness", "paperGrainDensity", "flow"), store.pinned(user, userPreset))
        assertEquals(listOf("smoothing", "hardness", "paperGrainDensity"), store.pinned(pencil, pencilPreset))
    }

    @Test fun pinsSurviveAStoreReload() {
        val record = MemoryRecord()
        PreferenceBrushPropertyPinStore(record).apply {
            toggle(pen, "flow", false)
            toggle(pen, "flow", true)
            setFamily(BrushFamily.AIRBRUSH, listOf("flow"))
        }
        val reloaded = PreferenceBrushPropertyPinStore(record)
        assertEquals(listOf("smoothing", "flow").filter { it in penPreset.pinnableOptionIds() }, reloaded.pinned(pen, penPreset))
        assertEquals(listOf("flow"), reloaded.load().byFamily[BrushFamily.AIRBRUSH])
        assertEquals(PreferenceBrushPropertyPinStore(record).load(), reloaded.load())
    }

    @Test fun aDamagedRecordFallsBackToTheDefaults() {
        assertNull(BrushPropertyPins.decodeOrNull("{not json"))
        val store = PreferenceBrushPropertyPinStore(MemoryRecord("{not json"))
        assertEquals(FamilyDefaultBrushPins.getValue(BrushFamily.PENCIL), store.pinned(pencil, pencilPreset))
    }

    @Test fun aRecordFromANewerVersionStillLoads() {
        val text = """{"byBrush":{"${pen.id}":["flow"]},"byFamily":{},"order":"later"}"""
        assertEquals(listOf("flow"), PreferenceBrushPropertyPinStore(MemoryRecord(text)).pinned(pen, penPreset))
    }

    @Test fun changesAreAnnounced() = runBlocking {
        val store = PreferenceBrushPropertyPinStore(MemoryRecord())
        val next = async { withTimeout(2_000) { store.changes.first() } }
        yield()
        store.toggle(pen, "flow", false)
        next.await()
        assertTrue(store.load().byBrush.containsKey(pen.id))
        store.clear()
        assertEquals(BrushPropertyPins(), store.load())
    }
}
