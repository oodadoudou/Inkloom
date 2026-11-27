package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A fresh install docks Layers on the right as CSP's tablet layout does; a phone shows the dock as icons. */
class FreshInstallLayoutTest {
    @Test
    fun tabletDocksLayersOpenBesideTheCanvas() {
        val layout = BuiltInWorkspaces.freshInstall(1280f)
        assertTrue(EditorPanelLayouts.isValid(layout))
        assertTrue(EditorPanel.LAYERS in EditorPanelLayouts.members(layout.dock))
        assertTrue(EditorPanel.LAYERS in layout.open)
        assertEquals(DockDisplay.NORMAL, EditorPanelLayouts.dockDisplay(layout, BrushPanelPairing.LAYERS_ID))
        val slots = EditorPanelLayouts.slots(layout, 1280f, 700f)
        val canvas = slots.single { it.node is PanelNode.Canvas }.rect
        val layers = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(EditorPanel.LAYERS) == true }.rect
        assertTrue("Layers sits right of the canvas", layers.x >= canvas.x + canvas.width - 1f)
        assertTrue("The canvas keeps most of the window", canvas.width >= 900f)
    }

    @Test
    fun phoneKeepsTheLayersDockAsIcons() {
        listOf(320f, 375f, 430f).forEach { width ->
            val layout = BuiltInWorkspaces.freshInstall(width)
            assertTrue(EditorPanelLayouts.isValid(layout))
            assertEquals(DockDisplay.ICONS, EditorPanelLayouts.dockDisplay(layout, BrushPanelPairing.LAYERS_ID))
        }
    }

    @Test
    fun theDefaultLayoutStaysFloatingForEveryoneElse() {
        val defaults = EditorPanelLayout()
        assertTrue(EditorPanel.LAYERS !in EditorPanelLayouts.members(defaults.dock))
        assertTrue(defaults.open.isEmpty())
    }
}
