package app.inkloom.brushpresetv5

import android.view.KeyEvent
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.CommandShortcuts
import app.inkloom.settings.CspShortcutResolver
import app.inkloom.settings.LegacyShortcutImport
import app.inkloom.settings.ShortcutChord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** CSP's brush and particle density commands on Ctrl+Shift+O / P and K / L. */
class BrushDensityCommandsTest {
    private val pencil = BrushPresetV5Import.requirePreset(SystemBrushCatalog.brushes.first { it.id == "system-hb-pencil" })

    private fun key(code: Int, bindings: List<app.inkloom.settings.ShortcutBinding> = CspShortcutResolver.defaultBindings) =
        CspShortcutResolver.resolveBinding(ShortcutChord(code, ctrl = true, shift = true), bindings)?.let(CommandShortcuts::commandOf)

    @Test fun `ctrl shift O P K L are CSP's density commands, and an older saved list gains them`() {
        val expected = listOf(CommandCatalog.BRUSH_DENSITY_DOWN, CommandCatalog.BRUSH_DENSITY_UP, CommandCatalog.PARTICLE_DENSITY_DOWN, CommandCatalog.PARTICLE_DENSITY_UP)
        val codes = listOf(KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_K, KeyEvent.KEYCODE_L)
        assertEquals(expected, codes.map { key(it) })
        val older = LegacyShortcutImport.defaultsBeforeCspExactKeys
        assertEquals(listOf(null, null, null, null), codes.map { key(it, older) })
        assertEquals(expected, codes.map { key(it, LegacyShortcutImport.migrated(older)) })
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
