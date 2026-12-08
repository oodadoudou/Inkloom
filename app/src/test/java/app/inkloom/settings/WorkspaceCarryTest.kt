package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The workspace: the palette layout with the shortcut settings and the command bar, and Reload. */
class WorkspaceCarryTest {
    private val myKeys = CommandShortcuts.bind(DefaultShortcutResolver.defaultBindings, CommandCatalog.FLATTEN, ShortcutChord(KeyEvent.KEYCODE_F9))
    private val myBar = QuickAccessSets.withItem(QuickAccess(), QuickAccessItem.command(CommandCatalog.FLATTEN))
    private val painting = AppSettings(shortcutBindings = myKeys, quickAccess = myBar, showToolbar = false)

    @Test fun `a saved workspace carries the shortcuts and the command bar it was saved with`() {
        val saved = NamedPanelLayouts().save("Inking", EditorPanelLayout(), ToolRailLayout.capture(painting), painting).entries.single()
        assertTrue(saved.carriesSettings)
        val fresh = AppSettings()
        val all = WorkspaceCarry.apply(fresh, saved, shortcuts = true, commandBar = true)
        assertEquals(myKeys, all.shortcutBindings)
        assertEquals(myBar, all.quickAccess)
        assertFalse("the tool rail always follows the workspace", all.showToolbar)
    }

    @Test fun `the command bar palette's commands come back with the workspace`() {
        val mine = painting.copy(canvasPreferences = CanvasPreferences(commandBar = listOf(ShortcutAction.UNDO.name)).encode())
        val saved = NamedPanelLayouts().save("Inking", EditorPanelLayout(), ToolRailLayout.capture(mine), mine).entries.single()
        fun bar(settings: AppSettings) = CanvasPreferences.decode(settings.canvasPreferences).commandBar
        assertEquals(listOf(ShortcutAction.UNDO.name), bar(WorkspaceCarry.apply(AppSettings(), saved, shortcuts = false, commandBar = true)))
        assertEquals(bar(AppSettings()), bar(WorkspaceCarry.apply(AppSettings(), saved, shortcuts = false, commandBar = false)))
    }

    @Test fun `switching applies only what was asked for`() {
        val saved = NamedPanelLayouts().save("Inking", EditorPanelLayout(), ToolRailLayout.capture(painting), painting).entries.single()
        val fresh = AppSettings()
        val keysOnly = WorkspaceCarry.apply(fresh, saved, shortcuts = true, commandBar = false)
        assertEquals(myKeys, keysOnly.shortcutBindings)
        assertEquals("the command bar in use stays", fresh.quickAccess, keysOnly.quickAccess)
        val neither = WorkspaceCarry.apply(fresh, saved, shortcuts = false, commandBar = false)
        assertEquals(fresh.shortcutBindings, neither.shortcutBindings)
        assertEquals(fresh.quickAccess, neither.quickAccess)
        assertFalse(neither.showToolbar)
    }

    @Test fun `a layout saved before workspaces carried settings changes neither`() {
        val old = NamedPanelLayout("Old", EditorPanelLayout())
        assertFalse(old.carriesSettings)
        val mine = AppSettings(shortcutBindings = myKeys, quickAccess = myBar)
        assertEquals(mine, WorkspaceCarry.apply(mine, old, shortcuts = true, commandBar = true))
    }

    @Test fun `shortcuts carried from older defaults gain the keys added since`() {
        val former = LegacyShortcutImport.defaultsBeforeExactKeys.filterNot { it.action == ShortcutAction.HAND_TOOL }
        val saved = NamedPanelLayout("Old keys", EditorPanelLayout(), shortcuts = ShortcutBindingCodec.encode(former), shortcutDefaults = 5)
        val applied = WorkspaceCarry.apply(AppSettings(), saved, shortcuts = true, commandBar = true).shortcutBindings
        assertEquals(CommandCatalog.SELECT_LAYER_TOOL, DefaultShortcutResolver.resolveBinding(ShortcutChord(KeyEvent.KEYCODE_D), applied)?.command)
        assertNull("a key the workspace had removed stays removed", DefaultShortcutResolver.resolveBinding(ShortcutChord(KeyEvent.KEYCODE_H), applied))
    }

    @Test fun `a workspace file keeps what the workspace carries, and files from before still open`() {
        val layouts = NamedPanelLayouts().save("Inking", EditorPanelLayout(), ToolRailLayout.capture(painting), painting)
        val rail = ToolRailLayout.capture(AppSettings())
        val decoded = WorkspaceLayoutCodec.decode(WorkspaceLayoutCodec.encode(PanelWorkspaceBackup(EditorPanelLayout(), layouts), rail)).getOrThrow()
        val saved = decoded.workspace.namedLayouts.entries.single()
        assertEquals(myKeys, WorkspaceCarry.apply(AppSettings(), saved, shortcuts = true, commandBar = true).shortcutBindings)
        assertEquals(myBar, WorkspaceCarry.apply(AppSettings(), saved, shortcuts = true, commandBar = true).quickAccess)
        // A file written before workspaces carried settings has none of the three fields.
        val written = String(WorkspaceLayoutCodec.encode(PanelWorkspaceBackup(EditorPanelLayout(), NamedPanelLayouts().save("Old", EditorPanelLayout(), rail)), rail))
        val before = written.replace(Regex(",\\s*\"shortcuts\": null,\\s*\"shortcutDefaults\": 0,\\s*\"commandBar\": null"), "")
        assertTrue("the fields were in the file", before.length < written.length)
        assertFalse(WorkspaceLayoutCodec.decode(before.toByteArray()).getOrThrow().workspace.namedLayouts.entries.single().carriesSettings)
    }

    @Test fun `reload goes back to the workspace in use as it was saved`() {
        val layouts = NamedPanelLayouts().save("Inking", EditorPanelLayout(), ToolRailLayout.capture(painting), painting)
        assertEquals(layouts.entries.single(), WorkspaceCarry.reloadTarget("Inking", layouts))
        assertNull("none in use", WorkspaceCarry.reloadTarget(null, layouts))
        assertNull("deleted since", WorkspaceCarry.reloadTarget("Inking", layouts.delete("Inking")))
        val twoColumn = WorkspaceCarry.reloadTarget(WorkspaceCarry.builtInKey(BuiltInWorkspace.TWO_COLUMN), layouts)
        assertEquals("a built-in one reloads as shipped", BuiltInWorkspaces.snapshot(BuiltInWorkspace.TWO_COLUMN), twoColumn)
        val renamed = WorkspaceCarry.reloadTarget(WorkspaceCarry.builtInKey(BuiltInWorkspace.TWO_COLUMN).replace(BuiltInWorkspace.TWO_COLUMN.name, app.inkloom.document.LegacyKeys.EARLIER_TWO_COLUMN_WORKSPACE), layouts)
        assertEquals("one saved under its earlier name still reloads", twoColumn, renamed)
    }

    @Test fun `every palette has a pop-up command in its own group`() {
        val popups = CommandCatalog.all().filter { it.category == ShortcutCategory.POPUP_PALETTES }
        assertEquals(EditorPanel.entries.toSet(), popups.mapNotNull { CommandCatalog.popupPanel(it.id) }.toSet())
        assertEquals(EditorPanel.entries.size, popups.size)
        assertEquals(EditorPanel.WHEEL, CommandCatalog.popupPanel(CommandCatalog.popupId(EditorPanel.WHEEL)))
        assertNull(CommandCatalog.popupPanel(CommandCatalog.CLIP_LAYER))
        assertTrue(CommandCatalog.find(CommandCatalog.RELOAD_WORKSPACE) != null)
    }
}
