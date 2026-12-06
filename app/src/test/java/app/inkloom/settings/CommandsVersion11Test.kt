package app.inkloom.settings

import android.view.KeyEvent
import app.inkloom.document.PerspectiveRuler
import app.inkloom.document.VanishingPointSnap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandsVersion11Test {
    private fun key(code: Int, ctrl: Boolean = false, shift: Boolean = false, bindings: List<ShortcutBinding>) =
        DefaultShortcutResolver.resolveBinding(ShortcutChord(code, ctrl = ctrl, shift = shift), bindings)?.let(CommandShortcuts::commandOf)

    @Test fun `brackets step through the Brush Size presets and stop at either end`() {
        val presets = listOf(3f, 6f, 12f)
        assertEquals(12f, BrushSizePresets.step(presets, 7f, up = true, pixel = false))
        assertEquals(6f, BrushSizePresets.step(presets, 7f, up = false, pixel = false))
        assertEquals(6f, BrushSizePresets.step(presets, 12f, up = false, pixel = false))
        assertNull(BrushSizePresets.step(presets, 12f, up = true, pixel = false))
        assertNull(BrushSizePresets.step(presets, 3f, up = false, pixel = false))
    }

    @Test fun `a version 10 list gets the version 11 keys where they are still the old ones`() {
        val mine = ShortcutBinding(ShortcutAction.UNDO, ShortcutChord(KeyEvent.KEYCODE_F5))
        val saved = DefaultShortcutResolver.defaultsVersion10 + mine
        val migrated = LegacyShortcutImport.migrated(saved)
        assertEquals(ExtraCommandCatalog.SIZE_PREVIOUS, key(KeyEvent.KEYCODE_LEFT_BRACKET, bindings = migrated))
        assertEquals(ExtraCommandCatalog.CHANGE_CURRENT_COLOR, key(KeyEvent.KEYCODE_X, bindings = migrated))
        assertEquals(ExtraCommandCatalog.SUBTOOL_PREVIOUS, key(KeyEvent.KEYCODE_COMMA, bindings = migrated))
        assertNull("density has no default key", key(KeyEvent.KEYCODE_O, ctrl = true, shift = true, bindings = migrated))
        assertEquals(ShortcutAction.UNDO.name, key(KeyEvent.KEYCODE_F5, bindings = migrated))
        assertEquals("running it again changes nothing", migrated, LegacyShortcutImport.migrated(migrated))
    }

    @Test fun `keys the user deleted under version 10 stay deleted`() {
        val deleted = DefaultShortcutResolver.commandKeyDefaults.first { it.command != CommandCatalog.SAVE_AS && it.chord.keyCode != KeyEvent.KEYCODE_X }
        val swapOnX = DefaultShortcutResolver.defaultsVersion10.first { it.chord == ShortcutChord(KeyEvent.KEYCODE_X) }
        val saved = DefaultShortcutResolver.defaultsVersion10 - deleted - swapOnX
        val migrated = LegacyShortcutImport.migrated(saved, 10)
        assertTrue(deleted !in migrated)
        assertNull(key(KeyEvent.KEYCODE_X, bindings = migrated))
    }

    @Test fun `a density key the user kept stays`() {
        val saved = DefaultShortcutResolver.defaultsVersion10.filterNot { it == DefaultShortcutResolver.densityKeyDefaults[0] }
        val migrated = LegacyShortcutImport.migrated(saved)
        assertEquals(CommandCatalog.BRUSH_DENSITY_UP, key(KeyEvent.KEYCODE_P, ctrl = true, shift = true, bindings = migrated))
    }

    @Test fun `exclusive snap leaves only that vanishing point`() {
        val ruler = PerspectiveRuler(listOf(.1f, .5f, .9f, .5f, .5f, .1f))
        assertEquals(listOf(false, true, false), VanishingPointSnap.exclusive(ruler, 1)!!.snap)
        assertNull(VanishingPointSnap.exclusive(ruler, 3))
        assertEquals(listOf(false, false, false), VanishingPointSnap.toggledAll(ruler).snap)
    }
}
