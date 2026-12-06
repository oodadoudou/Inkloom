package app.inkloom.settings

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandShortcutsTest {
    @Test fun `every action, menu command and filter is in the catalog once`() {
        val ids = CommandCatalog.all().map(CommandSpec::id)
        assertEquals(ids.size, ids.toSet().size)
        ShortcutAction.entries.filter { it != ShortcutAction.COMMAND }.forEach { assertTrue(it.name in ids) }
        assertFalse(ShortcutAction.COMMAND.name in ids)
        assertTrue(CommandCatalog.filterId(RasterFilterPreset.LAST_KIND) in ids)
        assertTrue(listOf(CommandCatalog.CLEAR_LAYER, CommandCatalog.INVERT_SELECTION, CommandCatalog.EXPORT_PDF).all { it in ids })
    }

    @Test fun `lookup finds actions, menu commands and auto actions`() {
        assertEquals(ShortcutAction.UNDO, CommandCatalog.find("UNDO")?.action)
        assertEquals(ShortcutCategory.LAYERS, CommandCatalog.find(CommandCatalog.CLEAR_LAYER)?.category)
        assertEquals(3, CommandCatalog.find(CommandCatalog.filterId(3))?.filterKind)
        assertNull(CommandCatalog.find("auto.a"))
        val inked = CommandCatalog.find(CommandCatalog.autoActionCommandId("a"), listOf(AutoAction("a", "Inks")))
        assertEquals("a", inked?.autoActionId)
        assertEquals("Inks", inked?.english)
        assertNull(CommandCatalog.shortcutAction(ShortcutAction.COMMAND.name))
        assertNull(CommandCatalog.shortcutAction(CommandCatalog.CLEAR_LAYER))
    }

    @Test fun `a menu command binds through the command action and resolves`() {
        val chord = ShortcutChord(KeyEvent.KEYCODE_K, ctrl = true)
        val bindings = CommandShortcuts.bind(DefaultShortcutResolver.defaultBindings, CommandCatalog.CLEAR_LAYER, chord, ShortcutTrigger.HOLD)
        val resolved = DefaultShortcutResolver.resolveBinding(chord, bindings)
        assertEquals(ShortcutAction.COMMAND, resolved?.action)
        assertEquals(CommandCatalog.CLEAR_LAYER, resolved?.command)
        assertEquals("commands only tap", ShortcutTrigger.PRESS, resolved?.trigger)
        assertEquals(CommandCatalog.CLEAR_LAYER, CommandShortcuts.commandOf(resolved!!))
        assertEquals(1, CommandShortcuts.bindingsFor(bindings, CommandCatalog.CLEAR_LAYER).size)
    }

    @Test fun `an action command keeps its own binding and hold trigger`() {
        val chord = ShortcutChord(KeyEvent.KEYCODE_J)
        val bindings = CommandShortcuts.bind(DefaultShortcutResolver.defaultBindings, ShortcutAction.EYEDROPPER_TOOL.name, chord, ShortcutTrigger.HOLD)
        val binding = DefaultShortcutResolver.resolveBinding(chord, bindings)
        assertEquals(ShortcutAction.EYEDROPPER_TOOL, binding?.action)
        assertNull(binding?.command)
        assertEquals(ShortcutTrigger.HOLD, binding?.trigger)
        assertNull("the old I key is replaced", DefaultShortcutResolver.resolve(ShortcutChord(KeyEvent.KEYCODE_I), bindings))
    }

    @Test fun `binding a used chord reports and removes the conflict`() {
        val undo = ShortcutChord(KeyEvent.KEYCODE_Z, ctrl = true)
        val conflict = CommandShortcuts.conflict(DefaultShortcutResolver.defaultBindings, CommandCatalog.FILL_SELECTION, undo)
        assertEquals(ShortcutAction.UNDO, conflict?.action)
        assertNull("no conflict with itself", CommandShortcuts.conflict(DefaultShortcutResolver.defaultBindings, ShortcutAction.UNDO.name, undo))
        assertNull("another device scope is separate", CommandShortcuts.conflict(DefaultShortcutResolver.defaultBindings, CommandCatalog.FILL_SELECTION, undo, "pad"))
        val bindings = CommandShortcuts.bind(DefaultShortcutResolver.defaultBindings, CommandCatalog.FILL_SELECTION, undo)
        assertEquals(CommandCatalog.FILL_SELECTION, DefaultShortcutResolver.resolveBinding(undo, bindings)?.command)
        assertTrue("Ctrl+Y still redoes", bindings.any { it.action == ShortcutAction.REDO })
        val other = CommandShortcuts.bind(bindings, CommandCatalog.INVERT_SELECTION, ShortcutChord(KeyEvent.KEYCODE_I, ctrl = true))
        assertEquals("binding one command leaves the others", 1, CommandShortcuts.bindingsFor(other, CommandCatalog.FILL_SELECTION).size)
    }

    @Test fun `restoring defaults and unbinding work for both kinds`() {
        val chord = ShortcutChord(KeyEvent.KEYCODE_F10)
        val menu = CommandShortcuts.bind(DefaultShortcutResolver.defaultBindings, CommandCatalog.CLEAR_LAYER, chord)
        assertEquals(DefaultShortcutResolver.defaultBindings, CommandShortcuts.restoreDefaults(menu, CommandCatalog.CLEAR_LAYER))
        assertTrue(CommandShortcuts.defaultsFor(CommandCatalog.CLEAR_LAYER).isEmpty())
        val action = CommandShortcuts.unbind(DefaultShortcutResolver.defaultBindings, ShortcutAction.UNDO.name)
        assertTrue(CommandShortcuts.bindingsFor(action, ShortcutAction.UNDO.name).isEmpty())
        assertEquals(CommandShortcuts.defaultsFor(ShortcutAction.UNDO.name),
            CommandShortcuts.bindingsFor(CommandShortcuts.restoreDefaults(action, ShortcutAction.UNDO.name), ShortcutAction.UNDO.name))
    }

    @Test fun `command bindings survive preferences and profiles while old values still decode`() {
        val bindings = CommandShortcuts.bind(DefaultShortcutResolver.defaultBindings, CommandCatalog.filterId(0),
            ShortcutChord(KeyEvent.KEYCODE_G, alt = true), deviceDescriptor = "pad", deviceName = "Pad")
        assertEquals(bindings, ShortcutBindingCodec.decode(ShortcutBindingCodec.encode(bindings)))
        assertEquals("action bindings keep the ten field form", 10, ShortcutBindingCodec.encode(listOf(bindings.first())).split(',').size)
        assertEquals(bindings, ShortcutProfileCodec.decode(ShortcutProfileCodec.encode(bindings)).getOrThrow())
        val orphan = """{"format":"inkloom-shortcuts","version":4,"bindings":[{"action":"COMMAND","keyCode":31,"ctrl":false,"alt":false,"shift":false,"scanCode":0,"matchMode":"KEY_CODE","trigger":"PRESS"},{"action":"UNDO","keyCode":54,"ctrl":true,"alt":false,"shift":false,"scanCode":0,"matchMode":"KEY_CODE","trigger":"PRESS"}]}"""
        val decoded = ShortcutProfileCodec.decode(orphan.toByteArray()).getOrThrow()
        assertEquals("the file's own binding comes first; the default keys added since follow", ShortcutAction.UNDO, decoded.first().action)
        assertTrue("a command binding without its command is dropped", decoded.none { it.action == ShortcutAction.COMMAND && it.command == null })
    }
}
