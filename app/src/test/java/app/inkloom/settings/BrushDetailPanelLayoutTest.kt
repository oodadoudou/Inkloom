package app.inkloom.settings

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** WP8b: the Studio is a palette of the panel layout, and layouts saved before it keep their shape. */
class BrushDetailPanelLayoutTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** A layout from before the Studio palette: colours docked right, brushes moved, pages open. */
    private val older = EditorPanelLayout().let { defaults ->
        val withoutDetail = defaults.copy(floating = defaults.floating.filterNot { EditorPanel.BRUSH_DETAIL in EditorPanelLayouts.members(it.node) })
        EditorPanelLayouts.move(withoutDetail, "colors", null, PanelDropTarget("canvas", PanelEdge.RIGHT), PanelRect(0f, 0f, 300f, 400f))
            .copy(open = setOf(EditorPanel.PAGES, EditorPanel.WHEEL), nextId = 9)
    }

    @Test fun aFreshLayoutHasTheStudioAsAClosedFloatingPalette() {
        val layout = EditorPanelLayout()
        assertTrue(EditorPanelLayouts.isValid(layout))
        val window = layout.floating.single { EditorPanel.BRUSH_DETAIL in EditorPanelLayouts.members(it.node) }
        assertEquals(BRUSH_DETAIL_ID, window.node.id)
        assertEquals("the Studio palette is alone in its window", listOf(EditorPanel.BRUSH_DETAIL), EditorPanelLayouts.members(window.node))
        assertFalse(EditorPanel.BRUSH_DETAIL in layout.open)
        assertTrue("wide enough for categories beside the rows", window.rect.width >= 480f)
        assertEquals("colours stay the front-most window", "colors", layout.floating.last().node.id)
    }

    @Test fun theStudioIsNotAColourPanel() {
        assertTrue(EditorPanel.BRUSH_DETAIL.ordinal < EditorPanel.WHEEL.ordinal)
        assertEquals(EditorPanel.WHEEL.ordinal + 4, EditorPanel.SLIDERS.ordinal)
    }

    @Test fun aSavedLayoutFromBeforeLoadsWithTheStudioClosedAndTheUsersArrangementKept() {
        assertFalse(EditorPanelLayouts.isValid(older))
        val decoded = json.decodeFromString(EditorPanelLayout.serializer(), json.encodeToString(EditorPanelLayout.serializer(), older))
        val upgraded = BrushPanelPairing.upgraded(EditorPanelLayouts.withAllPanels(decoded))
        assertTrue(EditorPanelLayouts.isValid(upgraded))
        assertEquals("the dock is untouched", older.dock, upgraded.dock)
        assertEquals("the user's windows are kept", older.floating, upgraded.floating.dropLast(1))
        val added = upgraded.floating.last()
        assertEquals(listOf(EditorPanel.BRUSH_DETAIL), EditorPanelLayouts.members(added.node))
        assertEquals("it takes the default place", EditorPanelLayout().floating.single { it.node.id == BRUSH_DETAIL_ID }.rect, added.rect)
        assertEquals("it arrives closed", older.open, upgraded.open)
        assertEquals(older.placed, upgraded.placed)
    }

    @Test fun namedAndOrientationLayoutsGainTheStudioClosedToo() {
        val saved = PanelWorkspaceBackup(older, NamedPanelLayouts(listOf(NamedPanelLayout("Inking", older))),
            orientationLayouts = mapOf("LANDSCAPE" to NamedPanelLayout("LANDSCAPE", older)))
        val decoded = json.decodeFromString(PanelWorkspaceBackup.serializer(), json.encodeToString(PanelWorkspaceBackup.serializer(), saved))
            .withAllPanels().withUpgradedDefaults()
        decoded.validate()
        val named = decoded.namedLayouts.entries.single()
        assertEquals("Inking", named.name)
        assertEquals(older.dock, named.layout.dock)
        assertFalse(EditorPanel.BRUSH_DETAIL in named.layout.open)
        assertFalse(EditorPanel.BRUSH_DETAIL in decoded.orientationLayouts.getValue("LANDSCAPE").layout.open)
    }

    @Test fun everyBuiltInWorkspaceHasTheStudioClosed() {
        BuiltInWorkspace.entries.forEach { workspace ->
            val layout = BuiltInWorkspaces.snapshot(workspace).layout
            assertTrue("$workspace is valid", EditorPanelLayouts.isValid(layout))
            assertFalse("$workspace opens without the Studio", EditorPanel.BRUSH_DETAIL in layout.open)
        }
    }

    @Test fun theStudioDocksAndFloatsLikeAnyPalette() {
        val layout = EditorPanelLayout().copy(open = setOf(EditorPanel.BRUSH_DETAIL))
        val docked = EditorPanelLayouts.move(layout, BRUSH_DETAIL_ID, null, PanelDropTarget("canvas", PanelEdge.LEFT), PanelRect(0f, 0f, 320f, 600f))
        assertTrue(EditorPanelLayouts.isValid(docked))
        assertTrue(EditorPanel.BRUSH_DETAIL in EditorPanelLayouts.members(docked.dock))
        assertTrue(EditorPanel.BRUSH_DETAIL in docked.placed)
        val slot = EditorPanelLayouts.slots(docked, 1200f, 800f).single { (it.node as? PanelNode.Tabs)?.panels == listOf(EditorPanel.BRUSH_DETAIL) }
        assertEquals(320f, slot.rect.width, 4f)
    }
}
