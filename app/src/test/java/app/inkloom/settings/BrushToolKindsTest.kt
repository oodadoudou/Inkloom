package app.inkloom.settings

import app.inkloom.model.BrushFormat
import app.inkloom.model.BrushToolBinding
import app.inkloom.model.BrushToolRole
import app.inkloom.model.Compatibility
import app.inkloom.model.EditorTool
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushToolKindsTest {
    private fun brush(id: String, name: String, group: String, role: BrushToolRole = BrushToolRole.PAINT, hidden: Boolean = false) = ImportedBrush(
        id = id, name = name, format = BrushFormat.SUT, compatibility = Compatibility.HIGH, sizeBytes = 1, report = emptyList(),
        groupName = group, hidden = hidden, toolBinding = BrushToolBinding(role),
    )

    private val factory = SystemBrushCatalog.brushes

    @Test fun everyFactoryCategoryBelongsToOneTool() {
        assertEquals(BrushToolKind.PEN, BrushToolKinds.ofCategory("Pen"))
        assertEquals("Crayon and pastel are in the Pencil tool", BrushToolKind.PENCIL, BrushToolKinds.ofCategory("Crayon"))
        assertEquals("Watercolour is in the Brush tool", BrushToolKind.BRUSH, BrushToolKinds.ofCategory("Watercolor"))
        assertEquals("The paint blend set is in the Brush tool", BrushToolKind.BRUSH, BrushToolKinds.ofCategory("Paint Blend"))
        assertEquals(BrushToolKind.AIRBRUSH, BrushToolKinds.ofCategory("Airbrush"))
        assertEquals(BrushToolKind.DECORATION, BrushToolKinds.ofCategory("Clothing"))
        assertEquals(BrushToolKind.ERASER, BrushToolKinds.ofCategory("Erasers"))
        assertEquals(BrushToolKind.BLEND, BrushToolKinds.ofCategory("Blend"))
        assertNull("Liquify keeps its own tool", BrushToolKinds.ofCategory("Liquify"))
        val categories = factory.map { it.groupName }.toSet()
        assertTrue(categories.all { it == "Liquify" || it == SystemBrushCatalog.EVERYDAY_GROUP || BrushToolKinds.ofCategory(it) != null })
        assertTrue("the everyday set has a tool for each brush instead",
            factory.filter { it.groupName == SystemBrushCatalog.EVERYDAY_GROUP }.all { BrushToolKinds.of(it, emptyMap()) != null })
        assertEquals(BrushToolKind.PEN, BrushToolKinds.of(SystemBrushCatalog.byId("system-g-pen")!!, emptyMap()))
        assertEquals(BrushToolKind.PENCIL, BrushToolKinds.of(SystemBrushCatalog.byId("system-wax-crayon")!!, emptyMap()))
    }

    @Test fun decorationHasItsStandardGroupsAndNoneIsEmpty() {
        val decoration = factory.filter { BrushToolKinds.of(it, emptyMap()) == BrushToolKind.DECORATION }
        assertEquals("the decoration groups' 13 and the everyday effect pen and scatter", 15, decoration.size)
        BrushToolKind.DECORATION.categories.forEach { group ->
            assertTrue("$group has brushes", decoration.any { it.groupName == group })
        }
        assertEquals(listOf("Lace", "Chain", "Stitch", "Pearl String", "Denim"), decoration.filter { it.groupName == "Clothing" }.map { it.name })
    }

    @Test fun userGroupsFollowTheirNameUntilMovedAndNestedGroupsTheirParent() {
        assertEquals(BrushToolKind.PENCIL, BrushToolKinds.ofGroup("Sketch pencils", emptyMap()))
        assertEquals("airbrush is not read as brush", BrushToolKind.AIRBRUSH, BrushToolKinds.ofGroup("My airbrushes", emptyMap()))
        assertEquals("pencil is not read as pen", BrushToolKind.PENCIL, BrushToolKinds.ofGroup("Pencil set", emptyMap()))
        assertEquals(BrushToolKind.PEN, BrushToolKinds.ofGroup("Inking pens", emptyMap()))
        assertEquals("an unknown name is a Brush group", BrushToolKind.BRUSH, BrushToolKinds.ofGroup("Favourites", emptyMap()))
        assertEquals("inside a factory category", BrushToolKind.PENCIL, BrushToolKinds.ofGroup("Pencil/Sketching", emptyMap()))
        val moved = BrushToolKinds.assign(emptyMap(), "Favourites", BrushToolKind.PEN)
        assertEquals(BrushToolKind.PEN, BrushToolKinds.ofGroup("Favourites", moved))
        assertEquals("children follow a moved group", BrushToolKind.PEN, BrushToolKinds.ofGroup("Favourites/Fine", moved))
        assertEquals("a factory category cannot be moved", emptyMap<String, BrushToolKind>(), BrushToolKinds.assign(emptyMap(), "Pen", BrushToolKind.BLEND))
        assertEquals("a brush dropped in a group takes its tool", BrushToolKind.PEN, BrushToolKinds.of(brush("a", "Soft round", "Favourites"), moved))
    }

    @Test fun brushesOutsideAnyGroupGoByRoleThenName() {
        assertEquals(BrushToolKind.ERASER, BrushToolKinds.of(brush("e", "Kneaded", "", BrushToolRole.ERASE), emptyMap()))
        assertEquals(BrushToolKind.BLEND, BrushToolKinds.of(brush("b", "Finger", "", BrushToolRole.SMUDGE), emptyMap()))
        assertNull(BrushToolKinds.of(brush("l", "Push", "", BrushToolRole.LIQUIFY), emptyMap()))
        assertEquals(BrushToolKind.PENCIL, BrushToolKinds.of(brush("p", "Real pencil", ""), emptyMap()))
        assertEquals(BrushToolKind.BRUSH, BrushToolKinds.of(brush("x", "Untitled", ""), emptyMap()))
    }

    @Test fun theLitToolFollowsTheEngineToolAndTheBrush() {
        val pencil = SystemBrushCatalog.byId("system-hb-pencil")!!
        assertEquals(BrushToolKind.PENCIL, BrushToolKinds.current(EditorTool.PEN, pencil, emptyMap()))
        assertEquals(BrushToolKind.ERASER, BrushToolKinds.current(EditorTool.ERASER, pencil, emptyMap()))
        assertEquals(BrushToolKind.BLEND, BrushToolKinds.current(EditorTool.SMUDGE, null, emptyMap()))
        assertEquals(BrushToolKind.PEN, BrushToolKinds.current(EditorTool.PEN, null, emptyMap()))
        val erasersAsPen = BrushToolKinds.assign(emptyMap(), "Odd", BrushToolKind.ERASER)
        assertEquals("a paint brush never lights the eraser", BrushToolKind.PEN, BrushToolKinds.current(EditorTool.PEN, brush("o", "Round", "Odd"), erasersAsPen))
        assertNull(BrushToolKinds.current(EditorTool.FILL, pencil, emptyMap()))
    }

    @Test fun eachToolReturnsToItsOwnLastBrush() {
        val brushes = factory + brush("mine", "My pencil", "Pencil/Sketching")
        assertEquals("system-g-pen", BrushToolKinds.rememberedBrush(BrushToolKind.PEN, emptyMap(), brushes, emptyMap())?.id)
        var memory = emptyMap<BrushToolKind, String>()
        memory = BrushToolKinds.remember(memory, SystemBrushCatalog.byId("system-ink-g-pen")!!, emptyMap())
        memory = BrushToolKinds.remember(memory, brushes.last(), emptyMap())
        assertEquals("system-ink-g-pen", BrushToolKinds.rememberedBrush(BrushToolKind.PEN, memory, brushes, emptyMap())?.id)
        assertEquals("mine", BrushToolKinds.rememberedBrush(BrushToolKind.PENCIL, memory, brushes, emptyMap())?.id)
        val hidden = brushes.map { if (it.id == "mine") it.copy(hidden = true) else it }
        assertEquals("a hidden brush falls back to the tool's first", "system-technical-pencil",
            BrushToolKinds.rememberedBrush(BrushToolKind.PENCIL, memory, hidden, emptyMap())?.id)
        val decoded = BrushToolKinds.decodeKindBrushes(BrushToolKinds.encodeKindBrushes(memory))
        assertEquals(memory, decoded)
        assertEquals(emptyMap<BrushToolKind, String>(), BrushToolKinds.decodeKindBrushes("not json"))
    }

    @Test fun movedGroupsSurviveRenameDeleteAndASettingsRoundTrip() {
        val moved = BrushToolKinds.assign(emptyMap(), "Inks", BrushToolKind.BLEND)
        val renamed = BrushToolKinds.renamed(moved, "Inks", "Wet inks")
        assertEquals(BrushToolKind.BLEND, BrushToolKinds.ofGroup("Wet inks", renamed))
        val byName = BrushToolKinds.renamed(emptyMap(), "Favourites", "Pencils I like")
        assertEquals("a rename that suggests another tool keeps the group where it was", BrushToolKind.BRUSH, BrushToolKinds.ofGroup("Pencils I like", byName))
        assertEquals(emptyMap<String, BrushToolKind>(), BrushToolKinds.deleted(renamed, "Wet inks"))
        assertEquals(renamed, BrushToolKinds.decodeGroupKinds(BrushToolKinds.encodeGroupKinds(renamed)))
        assertEquals("factory categories are not stored", emptyMap<String, BrushToolKind>(), BrushToolKinds.decodeGroupKinds("{\"Pen\":\"BLEND\"}"))
    }

    @Test fun aToolsPopUpListsOnlyItsGroups() {
        val groups = listOf("Pen", "Pencil", "Pencil/Sketching", "Crayon", "Brush", "Watercolor", "Liquify", "Inks", "Favourites")
        val moved = BrushToolKinds.assign(emptyMap(), "Favourites", BrushToolKind.PENCIL)
        assertEquals(listOf("Pencil", "Pencil/Sketching", "Crayon", "Favourites"), BrushToolKinds.groupsOf(BrushToolKind.PENCIL, groups, moved))
        assertEquals(listOf("Pen", "Inks"), BrushToolKinds.groupsOf(BrushToolKind.PEN, groups, moved))
        assertEquals(listOf("Brush", "Watercolor"), BrushToolKinds.groupsOf(BrushToolKind.BRUSH, groups, moved))
        assertEquals("Crayon", BrushToolKinds.popupGroup(BrushToolKind.PENCIL, SystemBrushCatalog.byId("system-wax-crayon"), emptyMap()))
        assertEquals("Pencil", BrushToolKinds.popupGroup(BrushToolKind.PENCIL, SystemBrushCatalog.byId("system-g-pen"), emptyMap()))
    }

    @Test fun shortcutsToggleAndStepThroughTheTools() {
        assertEquals(BrushToolKind.PENCIL, BrushToolKinds.shortcutKind(ShortcutBrushGroup.PEN, BrushToolKind.PEN, toggle = true))
        assertEquals(BrushToolKind.PEN, BrushToolKinds.shortcutKind(ShortcutBrushGroup.PEN, BrushToolKind.PENCIL, toggle = true))
        assertEquals(BrushToolKind.PEN, BrushToolKinds.shortcutKind(ShortcutBrushGroup.PEN, BrushToolKind.PEN))
        assertEquals(BrushToolKind.AIRBRUSH, BrushToolKinds.shortcutKind(ShortcutBrushGroup.BRUSH, BrushToolKind.BRUSH, toggle = true))
        assertEquals(BrushToolKind.DECORATION, BrushToolKinds.shortcutKind(ShortcutBrushGroup.BRUSH, BrushToolKind.AIRBRUSH, toggle = true))
        assertEquals(BrushToolKind.BRUSH, BrushToolKinds.shortcutKind(ShortcutBrushGroup.BRUSH, BrushToolKind.DECORATION, toggle = true))
        assertEquals(BrushToolKind.BRUSH, BrushToolKinds.shortcutKind(ShortcutBrushGroup.BRUSH, BrushToolKind.PEN, toggle = true))
        val settings = AppSettings(brushKindBrushes = mapOf(BrushToolKind.PENCIL to "system-6b-pencil"))
        assertEquals("system-6b-pencil", BrushToolKinds.shortcutBrush(BrushToolKind.PENCIL, settings, factory)?.id)
        val targeted = settings.copy(shortcutBrushGroupTargets = ShortcutBrushGroupTargets(pencil = "Crayon"))
        assertEquals("a group set in Settings wins", "Crayon", BrushToolKinds.shortcutBrush(BrushToolKind.PENCIL, targeted, factory)?.groupName)
    }
}
