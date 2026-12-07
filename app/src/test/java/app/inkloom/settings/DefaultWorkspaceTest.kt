package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every editor opens in the default workspace; an install's own layout is kept by name. */
class DefaultWorkspaceTest {
    private val shipped = BuiltInWorkspaces.snapshot(DefaultWorkspace.workspace)
    private val mine = EditorPanelLayout().copy(open = setOf(EditorPanel.LAYERS, EditorPanel.NAVIGATOR))
    private val settings = AppSettings()

    @Test fun `the default workspace is the two-column one`() {
        assertEquals(BuiltInWorkspace.TWO_COLUMN, DefaultWorkspace.workspace)
        assertTrue(shipped.layout.compact)
    }

    @Test fun `a fresh install opens in the default workspace with nothing else saved`() {
        val fresh = PanelWorkspaceBackup(EditorPanelLayout(), NamedPanelLayouts())
        val adopted = DefaultWorkspace.adopt(fresh, hadOwnLayout = false, previousName = "Previous layout", settings = settings)
        assertEquals(shipped.layout, adopted.layout)
        assertEquals(emptyList<NamedPanelLayout>(), adopted.namedLayouts.entries)
    }

    @Test fun `an install with its own layout keeps it by name and moves every orientation`() {
        val saved = NamedPanelLayouts().save("Inking", EditorPanelLayout())
        val backup = PanelWorkspaceBackup(mine, saved, orientationLayouts = mapOf(
            "PORTRAIT" to NamedPanelLayout("PORTRAIT", mine), "LANDSCAPE" to NamedPanelLayout("LANDSCAPE", mine)))
        val adopted = DefaultWorkspace.adopt(backup, hadOwnLayout = true, previousName = "Previous layout", settings = settings)
        assertEquals(shipped.layout, adopted.layout)
        assertEquals(listOf("Inking", "Previous layout"), adopted.namedLayouts.entries.map { it.name })
        assertEquals("the old layout comes back from the Workspace menu", mine, adopted.namedLayouts.entries.last().layout)
        adopted.orientationLayouts.values.forEach { assertEquals(shipped.layout, it.layout) }
        adopted.validate()
    }
}
