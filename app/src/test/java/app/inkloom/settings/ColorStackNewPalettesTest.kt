package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorStackNewPalettesTest {
    private val preset = BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN).layout
    private val added = listOf(EditorPanel.INTERMEDIATE_BAR, EditorPanel.SCRATCH)

    private fun docked(layout: EditorPanelLayout, panel: EditorPanel) =
        EditorPanelLayouts.tabsIdOf(layout, panel)?.let { EditorPanelLayouts.find(layout.dock, it) }

    /** A compact layout saved before these palettes existed: the stack without them, as it was then. */
    private fun savedBefore(): EditorPanelLayout {
        var layout = preset
        added.forEach { panel ->
            layout = EditorPanelLayouts.move(layout, EditorPanelLayouts.tabsIdOf(layout, panel)!!, panel, null, PanelRect(850f, 360f, 260f, 200f))
        }
        return layout
    }

    @Test fun theCompactColumnStacksTheBarAndTheScratchPadUnderTheOtherPalettes() {
        added.forEach { assertNotNull("$it is under the wheel", docked(preset, it)) }
        val opened = preset.copy(open = preset.open + EditorPanel.SLIDERS + added)
        val slots = EditorPanelLayouts.slots(opened, 1440f, 860f)
        fun at(panel: EditorPanel) = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect
        val order = listOf(EditorPanel.WHEEL, EditorPanel.SLIDERS, EditorPanel.INTERMEDIATE_BAR, EditorPanel.SCRATCH, EditorPanel.TOOLBOX).map(::at)
        order.zipWithNext().forEach { (above, below) -> assertTrue("$above over $below", above.bottom <= below.y + 1.5f) }
        assertEquals(BuiltInWorkspaces.TWO_COLUMN_INNER, at(EditorPanel.SCRATCH).width, 2f)
        // The bar is one row: down to the smallest palette height, the scratch pad under it gets the larger share.
        assertTrue("bar ${at(EditorPanel.INTERMEDIATE_BAR).height} vs pad ${at(EditorPanel.SCRATCH).height}",
            at(EditorPanel.INTERMEDIATE_BAR).height <= at(EditorPanel.SCRATCH).height)
        assertTrue(EditorPanelLayouts.isValid(opened))
    }

    @Test fun anOlderCompactLayoutTakesThemIntoTheStackWhenTheirSwitchTurnsThemOn() {
        val before = savedBefore()
        added.forEach { assertNull("$it floats in the older layout", docked(before, it)) }
        var layout = before
        added.forEach { panel ->
            layout = BuiltInWorkspaces.intoColorStack(layout, panel)
            assertNotNull("$panel joined the column", docked(layout, panel))
        }
        assertTrue(EditorPanelLayouts.isValid(layout))
        val slots = EditorPanelLayouts.slots(layout.copy(open = layout.open + added), 1440f, 860f)
        fun at(panel: EditorPanel) = slots.single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect
        assertTrue("the scratch pad under the bar", at(EditorPanel.INTERMEDIATE_BAR).bottom <= at(EditorPanel.SCRATCH).y + 1.5f)
        assertTrue("both over the toolbox", at(EditorPanel.SCRATCH).bottom <= at(EditorPanel.TOOLBOX).y + 1.5f)
        assertTrue("the bar takes the smaller share", at(EditorPanel.INTERMEDIATE_BAR).height < at(EditorPanel.SCRATCH).height)
        // Already in the column, or a roomy layout: nothing moves.
        assertSame(layout, BuiltInWorkspaces.intoColorStack(layout, EditorPanel.SCRATCH))
        val roomy = before.copy(compact = false)
        assertSame(roomy, BuiltInWorkspaces.intoColorStack(roomy, EditorPanel.SCRATCH))
    }
}
