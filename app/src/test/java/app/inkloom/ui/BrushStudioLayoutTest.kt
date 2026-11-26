package app.inkloom.ui

import app.inkloom.brushpresetv5.BrushOptionDescriptors
import app.inkloom.brushpresetv5.BrushOptionGroup
import app.inkloom.brushpresetv5.BrushPresetV5Import
import app.inkloom.brushpresetv5.OwnedBrushPreset
import app.inkloom.brushpresetv5.PresetOwnership
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.BrushPinRecord
import app.inkloom.settings.BrushStudioCategoryStore
import app.inkloom.settings.PreferenceBrushPropertyPinStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushStudioLayoutTest {
    private val pencil = SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" }
    private val pencilPreset = BrushPresetV5Import.requirePreset(pencil)
    private val panels = BrushStudioLayout.panels(BrushOptionDescriptors.productionPanels(pencilPreset))

    @Test fun propertiesLeadAndThePresetSizeIsGone() {
        assertEquals(BrushOptionGroup.BASIC, panels.first().first)
        assertTrue(panels.flatMap { it.second }.none { it.id == BrushStudioLayout.PRESET_SIZE })
        val basic = panels.first().second.map { it.id }
        assertTrue("opacity" in basic && "flow" in basic)
    }

    @Test fun otherCategoriesKeepTheirOrder() {
        val raw = BrushOptionDescriptors.productionPanels(pencilPreset).map { it.first }.filter { it != BrushOptionGroup.BASIC }
        assertEquals(raw, panels.drop(1).map { it.first })
        assertTrue(BrushOptionGroup.SOURCES in panels.map { it.first })
    }

    @Test fun aCategoryWithOnlyThePresetSizeIsDropped() {
        val size = BrushOptionDescriptors.option("size")
        val flow = BrushOptionDescriptors.option("flow")
        val laidOut = BrushStudioLayout.panels(listOf(BrushOptionGroup.SPACING to listOf(size), BrushOptionGroup.BASIC to listOf(size, flow)))
        assertEquals(listOf(BrushOptionGroup.BASIC), laidOut.map { it.first })
        assertEquals(listOf("flow"), laidOut.single().second.map { it.id })
    }

    @Test fun opensOnPropertiesThenOnTheLastUsedCategory() {
        val groups = panels.map { it.first }
        assertEquals(BrushOptionGroup.BASIC, BrushStudioLayout.initial(groups, null))
        assertEquals(BrushOptionGroup.PRESSURE, BrushStudioLayout.initial(groups, BrushOptionGroup.PRESSURE))
        val missing = BrushOptionGroup.entries.first { it !in groups }
        assertEquals("A category the brush no longer offers falls back to Properties",
            BrushOptionGroup.BASIC, BrushStudioLayout.initial(groups, missing))
        assertEquals(BrushOptionGroup.TIP, BrushStudioLayout.initial(listOf(BrushOptionGroup.TIP), null))
    }

    @Test fun pressureRowsPutSizeBeforeOpacity() {
        val pressure = panels.first { it.first == BrushOptionGroup.PRESSURE }
        val ids = BrushStudioLayout.rows(pressure.first, pressure.second).map { it.id }
        val firstOpacity = ids.indexOfFirst { "Opacity" in it }
        assertTrue(ids.takeWhile { "Size" in it }.isNotEmpty())
        assertTrue(firstOpacity < 0 || ids.drop(firstOpacity).none { "Size" in it })
    }

    @Test fun rowKindsFollowTheSetting() {
        assertEquals(BrushStudioRowKind.SWITCH, BrushStudioLayout.kind(BrushOptionDescriptors.option("pressureSizeEnabled")))
        assertEquals(BrushStudioRowKind.CURVE, BrushStudioLayout.kind(BrushOptionDescriptors.option("pressureSizeCurveShape")))
        assertEquals(BrushStudioRowKind.CHOICE, BrushStudioLayout.kind(BrushOptionDescriptors.option("blendMode")))
        assertEquals(BrushStudioRowKind.BAR, BrushStudioLayout.kind(BrushOptionDescriptors.option("flow")))
    }

    @Test fun barsPrintUnitValuesAsPercentAndTypingReadsThemBack() {
        val flow = BrushOptionDescriptors.option("flow")
        val shown = BrushStudioLayout.format(flow, .42f)
        assertEquals("42%", shown)
        val percent = ValueBarMath.percentOfUnit(shown, flow.valueRange)
        assertEquals(.5f, ValueBarMath.typed("50", flow.valueRange, percent)!!, 1e-4f)
        assertEquals(.5f, ValueBarMath.typed("50%", flow.valueRange, percent)!!, 1e-4f)
    }

    @Test fun theCanvasSizeMatchesTheContextBar() {
        val size = BrushStudioSize(12f, pixels = false) {}
        assertEquals(ContextBarSizes, size.range)
        assertEquals("12 px", size.format(12.4f))
        assertEquals("2.5 px", size.format(2.5f))
        assertEquals(ContextBarSizes.endInclusive, size.normalized(9_000f))
        val pixel = BrushStudioSize(3f, pixels = true) {}
        assertEquals(ContextBarPixelSizes, pixel.range)
        assertEquals(4f, pixel.normalized(3.6f))
        assertEquals("4 px", pixel.format(3.6f))
    }

    @Test fun curveButtonsLeaveCustomToTheEditor() {
        assertFalse(app.inkloom.brushpresetv5.PressureCurveShape.CUSTOM in PressureCurveShapes)
        assertEquals(3, PressureCurveShapes.size)
    }

    @Test fun categoryRecordsDecodeOnlyKnownNames() {
        assertEquals(BrushOptionGroup.PRESSURE, BrushStudioCategoryStore.decode("PRESSURE"))
        assertNull(BrushStudioCategoryStore.decode("Pressure"))
        assertNull(BrushStudioCategoryStore.decode(null))
    }

    @Test fun aStudioWithoutItsLibraryRecordPinsTheSameBrush() {
        val record = object : BrushPinRecord {
            var value: String? = null
            override fun read(): String? = value
            override fun write(value: String) { this.value = value }
        }
        val store = PreferenceBrushPropertyPinStore(record)
        val target = OwnedBrushPreset(pencilPreset, PresetOwnership.Factory(pencil.id)).pinTarget()
        assertEquals(pencil.id, target.id)
        store.toggle(target, "spacing", true)
        assertTrue("spacing" in store.pinned(pencil, pencilPreset))
        val user = OwnedBrushPreset(pencilPreset, PresetOwnership.User("mine", pencil.id)).pinTarget()
        assertEquals("A user copy inherits its factory's pins", store.pinned(pencil, pencilPreset), store.pinned(user, pencilPreset))
    }
}
