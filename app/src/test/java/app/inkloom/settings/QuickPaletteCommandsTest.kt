package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickPaletteCommandsTest {
    @Test fun `defaults are the eight slices from before and name real commands`() {
        assertEquals(QuickPaletteCommands.COUNT, QuickPaletteCommands.DEFAULT.size)
        assertEquals(QuickPaletteCommands.DEFAULT, AppSettings().quickPaletteCommands)
        assertTrue(QuickPaletteCommands.DEFAULT.all { CommandCatalog.find(it) != null })
        assertEquals(listOf("EYEDROPPER_TOOL", "TOGGLE_BRUSH_PANEL", "REDO", "TOGGLE_LAYER_PANEL",
            CommandCatalog.SWAP_COLORS, CommandCatalog.COLOR_PANEL, "UNDO", CommandCatalog.ERASER), QuickPaletteCommands.DEFAULT)
    }

    @Test fun `settings saved before the palette was editable decode to the defaults`() {
        assertEquals(QuickPaletteCommands.DEFAULT, QuickPaletteCommands.decode(null))
    }

    @Test fun `slots round trip, empty slots stay empty and lists are padded to eight`() {
        val slots = QuickPaletteCommands.withSlot(QuickPaletteCommands.DEFAULT, 2, null)
            .let { QuickPaletteCommands.withSlot(it, 7, CommandCatalog.autoActionCommandId("x")) }
        assertEquals("", slots[2])
        assertEquals("auto.x", slots[7])
        assertEquals(slots, QuickPaletteCommands.decode(QuickPaletteCommands.encode(slots)))
        val cleared = List(8) { "" }
        assertEquals(cleared, QuickPaletteCommands.decode(QuickPaletteCommands.encode(cleared)))
        assertEquals(listOf("UNDO") + List(7) { "" }, QuickPaletteCommands.normalize(listOf(" UNDO ")))
        assertEquals(8, QuickPaletteCommands.normalize(List(12) { "REDO" }).size)
        assertEquals("REDO", QuickPaletteCommands.normalize(listOf("RE|DO"))[0])
    }

    @Test fun `quick palette and auto actions survive a backup, and old backups use defaults`() {
        val settings = AppSettings(quickPaletteCommands = QuickPaletteCommands.withSlot(QuickPaletteCommands.DEFAULT, 0, CommandCatalog.CLEAR_LAYER),
            autoActions = listOf(AutoAction("a", "Inks", listOf("NEW_LAYER", CommandCatalog.filterId(0)))))
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(settings.quickPaletteCommands, restored.quickPaletteCommands)
        assertEquals(settings.autoActions, restored.autoActions)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{}}""".encodeToByteArray()
        val defaults = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertEquals(QuickPaletteCommands.DEFAULT, defaults.quickPaletteCommands)
        assertTrue(defaults.autoActions.isEmpty())
    }
}
