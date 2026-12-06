package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class BlendToolShortcutTest {
    private val blend = ShortcutBinding(ShortcutAction.BLEND_TOOL, ShortcutChord(KeyEvent.KEYCODE_J))

    @Test fun clipStudioPaintsToolKeysAreTheDefaults() {
        assertEquals(ShortcutAction.PEN_OR_PENCIL_GROUP, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_P)))
        assertEquals(DefaultShortcutResolver.brushKey, DefaultShortcutResolver.resolveBinding(ShortcutChord(KeyEvent.KEYCODE_B)))
        assertEquals(ShortcutAction.TOGGLE_ERASER, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_E)))
        assertEquals(ShortcutAction.BLEND_TOOL, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_J)))
        assertEquals(ShortcutCategory.TOOLS, ShortcutAction.BLEND_TOOL.category())
    }

    @Test fun savedDefaultsGainJAndCustomListsGetItOnlyWhereItIsFree() {
        val savedDefaults = LegacyShortcutImport.defaultsBeforeCommandKeys - blend
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.withBlendKey(LegacyShortcutImport.migrateLegacyDefaults(savedDefaults)))
        val custom = savedDefaults.map { if (it.action == ShortcutAction.BRUSH_GROUP) it.copy(chord = ShortcutChord(KeyEvent.KEYCODE_F12)) else it }
        assertEquals(custom + blend, LegacyShortcutImport.withBlendKey(LegacyShortcutImport.migrateLegacyDefaults(custom)))
        val jTaken = custom + ShortcutBinding(ShortcutAction.SELECT_TOOL, ShortcutChord(KeyEvent.KEYCODE_J))
        assertEquals("the user's J is kept", jTaken, LegacyShortcutImport.withBlendKey(jTaken))
        val blendElsewhere = custom + ShortcutBinding(ShortcutAction.BLEND_TOOL, ShortcutChord(KeyEvent.KEYCODE_F9))
        assertEquals(blendElsewhere, LegacyShortcutImport.withBlendKey(blendElsewhere))
    }
}
