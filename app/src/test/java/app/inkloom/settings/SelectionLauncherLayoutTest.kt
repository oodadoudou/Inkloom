package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectionLauncherLayoutTest {
    private val known = { id: String -> id == CommandCatalog.FLATTEN }

    @Test fun anArrangedLauncherComesBackAsArrangedAcrossRestartsAndBackups() {
        var items = SelectionLauncherLayout.decode("", known)
        assertEquals(SelectionLauncherLayout.defaultItems, items)
        items = SelectionLauncherLayout.move(items, items.indexOf(SelectionLauncherLayout.CROP), 0)
        items = SelectionLauncherLayout.remove(items, SelectionLauncherLayout.FILL)
        items = SelectionLauncherLayout.add(items, CommandCatalog.FLATTEN)
        val saved = SelectionLauncherLayout.encode(items)
        val settings = AppSettings(selectionLauncherItems = saved)
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        val back = SelectionLauncherLayout.decode(restored.selectionLauncherItems, known)
        assertEquals(items, back)
        assertEquals(SelectionLauncherLayout.CROP, back.first())
        assertTrue(SelectionLauncherLayout.FILL !in back)
        assertEquals(CommandCatalog.FLATTEN, back.last())
    }

    @Test fun anEmptiedLauncherStaysEmptyAndUnknownCommandsAreDropped() {
        assertEquals(emptyList<String>(), SelectionLauncherLayout.decode(SelectionLauncherLayout.encode(emptyList()), known))
        assertEquals(listOf(SelectionLauncherLayout.CROP), SelectionLauncherLayout.decode("launcher.crop,gone.command", known))
        assertEquals("a command is added once", listOf(CommandCatalog.FLATTEN),
            SelectionLauncherLayout.add(listOf(CommandCatalog.FLATTEN), CommandCatalog.FLATTEN))
    }
}
