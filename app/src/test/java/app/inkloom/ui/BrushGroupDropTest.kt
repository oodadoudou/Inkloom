package app.inkloom.ui

import app.inkloom.model.BrushFormat
import app.inkloom.model.Compatibility
import app.inkloom.model.ImportedBrush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushGroupDropTest {
    private fun brush(id: String, group: String, format: BrushFormat = BrushFormat.INKLOOM, order: Int = 0) = ImportedBrush(
        id = id, name = "Brush $id", format = format, compatibility = Compatibility.COMPLETE, sizeBytes = 1L,
        report = emptyList(), groupName = group, sortOrder = order,
    )
    private val factory = listOf(brush("g-pen", "Pen", BrushFormat.SYSTEM))
    private val mine = listOf(brush("a", "Inks", order = 0), brush("b", "Inks", order = 1), brush("c", "Sketch", order = 2))
    private fun ids(vararg id: String) = linkedSetOf(*id)
    private var next = 0
    private val newId = { "new-${next++}" }

    @Test fun aUserBrushDroppedOnAGroupMovesWithoutACopy() {
        val result = BrushGroupDrop.into(mine, factory, ids("a"), "Sketch", copy = false, copySuffix = "copy", newId = newId)
        assertEquals(mine.size, result.size)
        assertEquals("Sketch", result.single { it.id == "a" }.groupName)
        assertTrue(result.none { it.name.endsWith("copy") })
    }

    @Test fun aFactoryBrushDroppedOnAGroupIsCopiedUnderItsOwnName() {
        val result = BrushGroupDrop.into(mine, factory, ids("g-pen"), "Inks", copy = false, copySuffix = "copy", newId = newId)
        val copy = result.single { it.id == "new-0" }
        assertEquals("Brush g-pen", copy.name)
        assertEquals("Inks", copy.groupName)
        assertEquals(BrushFormat.INKLOOM, copy.format)
        assertEquals(3, copy.sortOrder)
        assertEquals(mine, result.dropLast(1))
    }

    @Test fun theCopyCommandCopiesEveryBrushWithASuffix() {
        val result = BrushGroupDrop.into(mine, factory, ids("a", "g-pen"), "Sketch", copy = true, copySuffix = "copy", newId = newId)
        assertEquals(mine, result.take(mine.size))
        assertEquals(listOf("Brush g-pen copy", "Brush a copy"), result.drop(mine.size).map { it.name })
        assertTrue(result.drop(mine.size).all { it.groupName == "Sketch" })
    }

    @Test fun aCopyCarriesItsOwnPresetIdentity() {
        val gPen = requireNotNull(app.inkloom.model.SystemBrushCatalog.byId("system-g-pen"))
        val result = BrushGroupDrop.into(mine, listOf(gPen), ids(gPen.id), "Inks", copy = true, copySuffix = "copy", newId = newId)
        val copy = result.single { it.id == "new-0" }
        val preset = requireNotNull(app.inkloom.brushpresetv5.BrushPresetV5Codec.decodeOrNull(copy.v5PresetJson))
        assertEquals(copy.id, preset.identity.id)
        assertEquals(copy.name, preset.identity.name)
        assertEquals(app.inkloom.brushpresetv5.BrushPresetV5Import.requirePreset(gPen).identity.renderBrushId, preset.identity.renderBrushId)
    }

    @Test fun onlyBrushesFromOtherGroupsJoin() {
        assertEquals(ids("c"), BrushGroupDrop.joining(ids("a", "c"), "inks", factory + mine))
        assertEquals(emptySet<String>(), BrushGroupDrop.joining(ids("g-pen"), "Pen", factory + mine))
    }

    @Test fun sizesReadAsTheContextBarShowsThem() {
        assertEquals("4.5 px", DisplayUnits.brushLength(4.5f))
        assertEquals("12 px", DisplayUnits.brushLength(12.4f))
    }
}
