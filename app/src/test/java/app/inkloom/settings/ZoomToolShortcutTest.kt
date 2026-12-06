package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomToolShortcutTest {
    @Test fun ctrlSpaceHoldsTheZoomToolBesideTheOtherViewTools() {
        val binding = DefaultShortcutResolver.resolveBinding(ShortcutChord(KeyEvent.KEYCODE_SPACE, ctrl = true))!!
        assertEquals(ShortcutAction.ZOOM_VIEW_TOOL, binding.action)
        assertEquals(ShortcutTrigger.HOLD, binding.trigger)
        assertEquals(ShortcutAction.HAND_TOOL, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_SPACE)))
        assertEquals(ShortcutAction.ROTATE_VIEW_TOOL, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_SPACE, shift = true)))
        assertEquals(ShortcutCategory.TOOLS, ShortcutAction.ZOOM_VIEW_TOOL.category())
    }

    @Test fun defaultsSavedBeforeTheZoomToolGainIt() {
        val former = LegacyShortcutImport.defaultsBeforeCommandKeys.filterNot { it.action == ShortcutAction.ZOOM_VIEW_TOOL }
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(former))
        val olderStill = former.filterNot { it.action in setOf(ShortcutAction.PREVIOUS_CEL, ShortcutAction.NEXT_CEL, ShortcutAction.NEW_CEL) }
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(olderStill))
        val customized = former.filterNot { it.action == ShortcutAction.HAND_TOOL }
        assertEquals(customized, LegacyShortcutImport.migrateLegacyDefaults(customized))
    }

    @Test fun defaultsSavedBeforeAltSpaceGainTheZoomOutHold() {
        val former = LegacyShortcutImport.defaultsBeforeCommandKeys.filterNot { it.action == ShortcutAction.ZOOM_VIEW_TOOL && it.chord.alt }
        assertEquals(LegacyShortcutImport.defaultsBeforeCommandKeys.size - 1, former.size)
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(former))
        val customized = former.filterNot { it.action == ShortcutAction.HAND_TOOL }
        assertEquals(customized, LegacyShortcutImport.migrateLegacyDefaults(customized))
    }
}
