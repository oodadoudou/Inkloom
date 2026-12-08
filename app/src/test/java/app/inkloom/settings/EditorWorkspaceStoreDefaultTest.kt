package app.inkloom.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Installs and settings backups made before the default workspace move to it once, keeping the user's layouts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class EditorWorkspaceStoreDefaultTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val shipped = BuiltInWorkspaces.snapshot(DefaultWorkspace.workspace)
    private val mine = EditorPanelLayout().copy(open = setOf(EditorPanel.LAYERS, EditorPanel.NAVIGATOR))
    private val settings = AppSettings()

    @Before fun clear() {
        context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun store() = EditorWorkspaceStore(context)

    @Test fun `an install from before the move opens in the default workspace once and a later switch stays`() {
        store().restore(PanelWorkspaceBackup(mine, NamedPanelLayouts().save("Inking", mine)))
        assertNotNull(store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = false))
        assertEquals(shipped.layout, store().load().layout)
        assertEquals(listOf("Inking", "Previous layout"), store().load().namedLayouts.entries.map { it.name })

        val switched = store().updateLayout(mine).layout
        assertNull("the move runs once", store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = false))
        assertEquals(switched, store().load().layout)
        assertEquals(DefaultWorkspace.VERSION, store().load().defaultWorkspaceVersion)
    }

    @Test fun `an install that made the first move and stayed in the default workspace gets the new one`() {
        store().restore(PanelWorkspaceBackup(mine, NamedPanelLayouts()))
        context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().putBoolean("defaultWorkspaceAdopted", true).commit()
        assertNotNull(store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = true))
        assertEquals(shipped.layout, store().load().layout)
        assertEquals("no copy of the earlier default", emptyList<NamedPanelLayout>(), store().load().namedLayouts.entries)
    }

    @Test fun `an install that made the first move and switched away keeps its workspace`() {
        val kept = store().restore(PanelWorkspaceBackup(mine, NamedPanelLayouts())).layout
        context.getSharedPreferences("inkloom_editor_panels", Context.MODE_PRIVATE).edit().putBoolean("defaultWorkspaceAdopted", true).commit()
        assertNull(store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = false))
        assertEquals(kept, store().load().layout)
    }

    @Test fun `a settings backup from before the move moves on import, a newer one keeps its layout`() {
        store().adoptDefault("Previous layout", settings, hadOwnLayout = false, inDefault = false)
        store().restore(PanelWorkspaceBackup(mine, NamedPanelLayouts().save("Inking", mine)), keepVersion = true)
        assertNotNull(store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = false))
        assertEquals(shipped.layout, store().load().layout)
        assertEquals(listOf("Inking", "Previous layout"), store().load().namedLayouts.entries.map { it.name })

        val newer = store().restore(PanelWorkspaceBackup(mine, NamedPanelLayouts(), defaultWorkspaceVersion = DefaultWorkspace.VERSION), keepVersion = true).layout
        assertNull(store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = false))
        assertEquals(newer, store().load().layout)
    }

    @Test fun `a layout file import keeps the install's progress`() {
        store().adoptDefault("Previous layout", settings, hadOwnLayout = false, inDefault = false)
        val imported = store().restore(PanelWorkspaceBackup(mine, NamedPanelLayouts())).layout
        assertNull(store().adoptDefault("Previous layout", settings, hadOwnLayout = true, inDefault = false))
        assertEquals(imported, store().load().layout)
    }
}
