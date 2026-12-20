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

    @Test fun `a workspace from before the move moves once and keeps the user's layouts`() {
        val saved = NamedPanelLayouts().save("Inking", EditorPanelLayout())
        val old = PanelWorkspaceBackup(mine, saved)
        val moved = requireNotNull(DefaultWorkspace.upgrade(old, inDefault = false, hadOwnLayout = true, previousName = "Previous layout", settings = settings))
        assertEquals(shipped.layout, moved.layout)
        assertEquals(listOf("Inking", "Previous layout"), moved.namedLayouts.entries.map { it.name })
        assertEquals(saved.entries.single(), moved.namedLayouts.entries.first())
        assertEquals(DefaultWorkspace.VERSION, moved.defaultWorkspaceVersion)
        assertEquals("only once", null, DefaultWorkspace.upgrade(moved.copy(layout = mine), inDefault = false, hadOwnLayout = true,
            previousName = "Previous layout", settings = settings))
    }

    @Test fun `an install already in the default workspace gets its newer version without a copy of the old one`() {
        val earlier = PanelWorkspaceBackup(mine, NamedPanelLayouts(), defaultWorkspaceVersion = 1)
        val moved = requireNotNull(DefaultWorkspace.upgrade(earlier, inDefault = true, hadOwnLayout = true, previousName = "Previous layout", settings = settings))
        assertEquals(shipped.layout, moved.layout)
        assertEquals(emptyList<NamedPanelLayout>(), moved.namedLayouts.entries)
        assertEquals(DefaultWorkspace.VERSION, moved.defaultWorkspaceVersion)
    }

    @Test fun `version 4 closes the brush sizes for the brush tiles and keeps the user's other sizes`() {
        val before = EditorPanelLayouts.update(shipped.layout, BrushPanelPairing.WINDOW_ID) { (it as PanelNode.Split).copy(fraction = .5f) }
            .copy(open = shipped.layout.open + EditorPanel.BRUSH_SIZE, wheelFolded = true)
        val earlier = PanelWorkspaceBackup(before, NamedPanelLayouts(), defaultWorkspaceVersion = 3,
            orientationLayouts = mapOf("LANDSCAPE" to NamedPanelLayout("LANDSCAPE", before)))
        val moved = requireNotNull(DefaultWorkspace.upgrade(earlier, inDefault = true, hadOwnLayout = true, previousName = "Previous layout", settings = settings))
        assertEquals(before.open - EditorPanel.BRUSH_SIZE, moved.layout.open)
        assertTrue("the folded wheel stays", moved.layout.wheelFolded)
        fun tall(layout: EditorPanelLayout, panel: EditorPanel) = EditorPanelLayouts.slots(layout, 1440f, 1030f)
            .single { (it.node as? PanelNode.Tabs)?.panels?.contains(panel) == true }.rect.height
        val open = before.copy(wheelFolded = false); val closed = moved.layout.copy(wheelFolded = false)
        assertEquals("the settings keep their height", tall(open, EditorPanel.PROPERTIES), tall(closed, EditorPanel.PROPERTIES), 2f)
        assertEquals("the tiles take the sizes' height", tall(open, EditorPanel.BRUSHES) + tall(open, EditorPanel.BRUSH_SIZE), tall(closed, EditorPanel.BRUSHES), 2f)
        assertEquals(moved.layout, moved.orientationLayouts.getValue("LANDSCAPE").layout)
        assertEquals(DefaultWorkspace.VERSION, moved.defaultWorkspaceVersion)
        val elsewhere = requireNotNull(DefaultWorkspace.upgrade(earlier, inDefault = false, hadOwnLayout = true, previousName = "Previous layout", settings = settings))
        assertEquals("another workspace stays", before, elsewhere.layout)
    }

    @Test fun `a workspace the user switched to after the first move stays`() {
        val switched = PanelWorkspaceBackup(mine, NamedPanelLayouts(), defaultWorkspaceVersion = 1)
        val kept = requireNotNull(DefaultWorkspace.upgrade(switched, inDefault = false, hadOwnLayout = true, previousName = "Previous layout", settings = settings))
        assertEquals(mine, kept.layout)
        assertEquals(DefaultWorkspace.VERSION, kept.defaultWorkspaceVersion)
    }

    @Test fun `a settings backup carries how far its workspace moved and an old one reads as not moved`() {
        val moved = PanelWorkspaceBackup(shipped.layout, NamedPanelLayouts(), defaultWorkspaceVersion = DefaultWorkspace.VERSION)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings, panelWorkspace = moved)).getOrThrow().panelWorkspace
        assertEquals(DefaultWorkspace.VERSION, restored?.defaultWorkspaceVersion)
        val old = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings, panelWorkspace = PanelWorkspaceBackup(mine, NamedPanelLayouts())))
            .getOrThrow().panelWorkspace
        assertEquals(0, old?.defaultWorkspaceVersion)
    }

    @Test fun `the default workspace in use is known under its earlier name too`() {
        assertTrue(WorkspaceCarry.isBuiltIn(WorkspaceCarry.builtInKey(DefaultWorkspace.workspace), DefaultWorkspace.workspace))
        assertTrue(WorkspaceCarry.isBuiltIn("builtin:" + app.inkloom.document.LegacyKeys.EARLIER_TWO_COLUMN_WORKSPACE, DefaultWorkspace.workspace))
        assertEquals(false, WorkspaceCarry.isBuiltIn(WorkspaceCarry.builtInKey(BuiltInWorkspace.PHOTOSHOP), DefaultWorkspace.workspace))
        assertEquals(false, WorkspaceCarry.isBuiltIn("MyInking", DefaultWorkspace.workspace))
        assertEquals(false, WorkspaceCarry.isBuiltIn(null, DefaultWorkspace.workspace))
    }
}
