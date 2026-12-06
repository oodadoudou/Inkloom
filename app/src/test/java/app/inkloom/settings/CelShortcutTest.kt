package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Test

class CelShortcutTest {
    private val celActions = setOf(ShortcutAction.PREVIOUS_CEL, ShortcutAction.NEXT_CEL, ShortcutAction.NEW_CEL)

    @Test fun celCommandsHaveDefaultKeysInTheAnimationGroup() {
        assertEquals(ShortcutAction.PREVIOUS_CEL, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_COMMA, alt = true)))
        assertEquals(ShortcutAction.NEXT_CEL, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_PERIOD, alt = true)))
        assertEquals(ShortcutAction.NEW_CEL, DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_N, ctrl = true, alt = true)))
        // The plain keys step sub tools.
        assertEquals(ExtraCommandCatalog.SUBTOOL_NEXT, DefaultShortcutResolver.resolveBinding(ShortcutChord(KeyEvent.KEYCODE_PERIOD))?.let(CommandShortcuts::commandOf))
        celActions.forEach { assertEquals(ShortcutCategory.ANIMATION, it.category()) }
    }

    @Test fun defaultsSavedBeforeTheCelCommandsGainThemButCustomSetsDoNot() {
        val former = LegacyShortcutImport.defaultsBeforeCommandKeys.filterNot { it.action in celActions }
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(former))
        val snapActions = setOf(ShortcutAction.TOGGLE_RULER, ShortcutAction.TOGGLE_ALIGNMENT_GUIDES, ShortcutAction.TOGGLE_GRID_SNAP)
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(former.filterNot { it.action in snapActions }))

        val customized = former.map { if (it.action == ShortcutAction.BRUSH_GROUP) it.copy(chord = ShortcutChord(KeyEvent.KEYCODE_F12)) else it }
        assertEquals(customized, LegacyShortcutImport.migrateLegacyDefaults(customized))
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(DefaultShortcutResolver.defaultBindings))
    }
}
