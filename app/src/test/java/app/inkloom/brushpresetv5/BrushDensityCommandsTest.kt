package app.inkloom.brushpresetv5

import android.view.KeyEvent
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.CommandShortcuts
import app.inkloom.settings.DefaultShortcutResolver
import app.inkloom.settings.LegacyShortcutImport
import app.inkloom.settings.ShortcutChord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CSP's brush and particle density commands on Ctrl+Shift+O / P and K / L. */
class BrushDensityCommandsTest {
    private val pencil = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })

    private fun key(code: Int, bindings: List<app.inkloom.settings.ShortcutBinding> = DefaultShortcutResolver.defaultBindings) =
        DefaultShortcutResolver.resolveBinding(ShortcutChord(code, ctrl = true, shift = true), bindings)?.let(CommandShortcuts::commandOf)

    @Test fun `density commands have no default key, as CSP's shortcut file`() {
        val codes = listOf(KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L)
        assertEquals(listOf(null, null, null, null), codes.map { key(it) })
        assertEquals(listOf(null, null, null, null), codes.map { key(it, LegacyShortcutImport.migrated(LegacyShortcutImport.defaultsBeforeExactKeys)) })
    }

    @Test fun `brush density steps the flow and particle density steps the spray, within range`() {
        val flow = pencil.deposition.flow
        val up = BrushDensityCommands.stepped(CommandCatalog.BRUSH_DENSITY_UP, pencil.copy(deposition = pencil.deposition.copy(flow = .5f)))!!
        assertEquals(.55f, up.deposition.flow, 1e-4f)
        val full = pencil.copy(deposition = pencil.deposition.copy(flow = 1f))
        assertNull("nothing to raise at full density", BrushDensityCommands.stepped(CommandCatalog.BRUSH_DENSITY_UP, full))
        assertNull("no spray, no particle density", BrushDensityCommands.stepped(CommandCatalog.PARTICLE_DENSITY_UP, pencil))
        val spray = BrushOptionDescriptors.option("sprayEnabled").apply(pencil, 1f)
        val denser = BrushDensityCommands.stepped(CommandCatalog.PARTICLE_DENSITY_UP, spray)!!
        assertEquals(spray.stamp!!.spray!!.density + 5f, denser.stamp!!.spray!!.density, 1e-4f)
        assertEquals(flow, denser.deposition.flow, 0f)
    }
}
