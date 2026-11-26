package app.inkloom.settings

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushPanelPairingTest {
    private val width = 1280f
    private val height = 760f

    /** The defaults shipped before the pairing: Brushes with Sub tools, Tool settings behind Layers. */
    private val legacy = EditorPanelLayout().let { layout ->
        layout.copy(floating = layout.floating.map { root ->
            when (root.node.id) {
                "brushes" -> FloatingPanels(PanelNode.Tabs("brushes", listOf(EditorPanel.BRUSHES, EditorPanel.SUBTOOLS)), PanelRect(720f, 12f, 340f, 600f))
                "layers" -> root.copy(node = PanelNode.Tabs("layers", listOf(EditorPanel.LAYERS, EditorPanel.PROPERTIES)))
                else -> root
            }
        })
    }

    private fun shown(layout: EditorPanelLayout): Set<EditorPanel> = EditorPanelLayouts.slots(layout, width, height)
        .mapNotNull { (it.node as? PanelNode.Tabs) }.flatMap { it.panels }.toSet()

    private fun rect(layout: EditorPanelLayout, panel: EditorPanel) = EditorPanelLayouts.slots(layout, width, height)
        .single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect

    @Test fun aFreshInstallShowsTheSettingsWheneverTheBrushesAreShown() {
        val fresh = EditorPanelLayout()
        assertTrue(EditorPanelLayouts.isValid(fresh))
        val opened = BrushPanelPairing.withOpen(fresh, EditorPanel.BRUSHES, true)
        assertEquals(setOf(EditorPanel.BRUSHES, EditorPanel.PROPERTIES), opened.open)
        assertTrue(shown(opened).containsAll(listOf(EditorPanel.BRUSHES, EditorPanel.PROPERTIES)))
        val list = rect(opened, EditorPanel.BRUSHES); val settings = rect(opened, EditorPanel.PROPERTIES)
        assertTrue("the list sits over the settings", list.bottom <= settings.y + 1f)
        assertEquals("one window, one width", list.width, settings.width, .5f)
        assertTrue("the list keeps the larger share", list.height > settings.height)
        val closed = BrushPanelPairing.withOpen(opened, EditorPanel.BRUSHES, false)
        assertTrue(closed.open.isEmpty())
        assertFalse(EditorPanel.PROPERTIES in BrushPanelPairing.withOpen(fresh, EditorPanel.LAYERS, true).open)
        assertEquals(listOf(EditorPanel.LAYERS), EditorPanelLayouts.members(EditorPanelLayouts.node(fresh, "layers")!!))
    }

    @Test fun settingsBehindATabOfTheSameGroupAreNotOpened() {
        val tabbed = EditorPanelLayouts.move(EditorPanelLayout(), BrushPanelPairing.SETTINGS_ID, null,
            PanelDropTarget(BrushPanelPairing.LIST_ID, PanelEdge.TAB, 2), PanelRect(0f, 0f, 300f, 300f))
        assertEquals(emptySet<EditorPanel>(), BrushPanelPairing.companions(tabbed, EditorPanel.BRUSHES))
        val elsewhere = EditorPanelLayouts.move(EditorPanelLayout(), BrushPanelPairing.SETTINGS_ID, null,
            PanelDropTarget("layers", PanelEdge.TAB, 1), PanelRect(0f, 0f, 300f, 300f))
        assertEquals(setOf(EditorPanel.BRUSHES), BrushPanelPairing.withOpen(elsewhere, EditorPanel.BRUSHES, true).open)
    }

    @Test fun aDockedPairOpensTogetherAndTheSettingsStayForOtherTools() {
        val docked = EditorPanelLayouts.move(EditorPanelLayout(), BrushPanelPairing.WINDOW_ID, null,
            PanelDropTarget("canvas", PanelEdge.LEFT), PanelRect(0f, 0f, 260f, 700f))
        val opened = BrushPanelPairing.withOpen(docked, EditorPanel.BRUSHES, true)
        assertEquals(setOf(EditorPanel.BRUSHES, EditorPanel.PROPERTIES), opened.open)
        assertEquals(setOf(EditorPanel.PROPERTIES), BrushPanelPairing.withOpen(opened, EditorPanel.BRUSHES, false).open)
    }

    @Test fun anUntouchedOldDefaultGetsThePairAndLosesNoPanel() {
        val old = legacy.copy(open = setOf(EditorPanel.BRUSHES, EditorPanel.LAYERS))
        assertTrue(EditorPanelLayouts.isValid(old))
        val upgraded = BrushPanelPairing.upgraded(old)
        assertTrue(EditorPanelLayouts.isValid(upgraded))
        assertEquals(EditorPanel.entries.toSet(), (EditorPanelLayouts.members(upgraded.dock) + upgraded.floating.flatMap { EditorPanelLayouts.members(it.node) }).toSet())
        assertEquals(EditorPanelLayout().floating, upgraded.floating)
        assertEquals(setOf(EditorPanel.BRUSHES, EditorPanel.LAYERS, EditorPanel.PROPERTIES), upgraded.open)
        assertEquals("upgrading twice changes nothing", upgraded, BrushPanelPairing.upgraded(upgraded))
        assertEquals(EditorPanelLayout(), BrushPanelPairing.upgraded(EditorPanelLayout()))
    }

    @Test fun anOldLayoutTheUserArrangedIsKept() {
        val moved = legacy.copy(placed = setOf(EditorPanel.BRUSHES, EditorPanel.SUBTOOLS))
        assertEquals(moved, BrushPanelPairing.upgraded(moved))
        val resized = legacy.copy(floating = legacy.floating.map { if (it.node.id == "brushes") it.copy(rect = it.rect.copy(height = 520f)) else it })
        assertEquals(resized, BrushPanelPairing.upgraded(resized))
        val propertiesFirst = legacy.copy(floating = legacy.floating.map {
            if (it.node.id == "layers") it.copy(node = PanelNode.Tabs("layers", listOf(EditorPanel.PROPERTIES, EditorPanel.LAYERS))) else it
        })
        assertEquals(propertiesFirst, BrushPanelPairing.upgraded(propertiesFirst))
        val docked = EditorPanelLayouts.move(legacy, "layers", null, PanelDropTarget("canvas", PanelEdge.RIGHT), PanelRect(0f, 0f, 300f, 400f))
        assertEquals(docked, BrushPanelPairing.upgraded(docked))
    }

    @Test fun savedWorkspacesUpgradeOnDecodeButNamedLayoutsStayTheUsers() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val saved = PanelWorkspaceBackup(legacy, NamedPanelLayouts(listOf(NamedPanelLayout("Inking", legacy))),
            orientationLayouts = mapOf("PORTRAIT" to NamedPanelLayout("PORTRAIT", legacy)))
        val decoded = json.decodeFromString(PanelWorkspaceBackup.serializer(), json.encodeToString(PanelWorkspaceBackup.serializer(), saved))
            .withAllPanels().withUpgradedDefaults()
        decoded.validate()
        assertEquals(EditorPanelLayout().floating, decoded.layout.floating)
        assertEquals(EditorPanelLayout().floating, decoded.orientationLayouts.getValue("PORTRAIT").layout.floating)
        assertEquals(legacy, decoded.namedLayouts.entries.single().layout)
        assertNotEquals(legacy, decoded.layout)
    }

    @Test fun paintingDocksTheBrushesOverTheirSettingsOnTheLeft() {
        val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.PAINTING).layout
        assertTrue(EditorPanelLayouts.isValid(preset))
        val docked = EditorPanelLayouts.members(preset.dock)
        assertTrue(docked.containsAll(listOf(EditorPanel.BRUSHES, EditorPanel.PROPERTIES)))
        assertTrue(preset.open.containsAll(listOf(EditorPanel.BRUSHES, EditorPanel.PROPERTIES)))
        val canvas = EditorPanelLayouts.slots(preset, width, height).single { it.node is PanelNode.Canvas }.rect
        val list = rect(preset, EditorPanel.BRUSHES); val settings = rect(preset, EditorPanel.PROPERTIES)
        assertTrue("left of the canvas", list.right <= canvas.x + 1f && settings.right <= canvas.x + 1f)
        assertTrue("list over settings", list.bottom <= settings.y + 1f)
    }
}
