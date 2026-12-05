package app.inkloom.document

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFontListsBackupTest {
    @Test fun fontListsAndFavouritesComeBackWithALibraryBackup() {
        val source = Files.createTempDirectory("font-lists-source").toFile()
        val target = Files.createTempDirectory("font-lists-target").toFile()
        try {
            FontLists(source).create("Titles")
            FontLists(source).setEntries("Titles", listOf("system:serif", "default"))
            FontFavorites(source).toggle("system:monospace")
            // The device restored onto already has a different list of the same name: both are kept.
            FontLists(target).create("Titles")
            val bytes = ByteArrayOutputStream().also { LibraryBackupService(source).export(emptyList(), emptyList(), emptyList(), it) }.toByteArray()
            LibraryBackupService(target).restore(ByteArrayInputStream(bytes))
            assertEquals(listOf(FontList("Titles"), FontList("Titles 2", listOf("system:serif", "default"))), FontLists(target).list())
            assertEquals(listOf("system:monospace"), FontFavorites(target).list())
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }

    @Test fun aListsImportedFontFollowsTheRestoredFont() {
        val entries = listOf("font:old", "system:serif", "font:gone")
        assertEquals(listOf("font:new", "system:serif"), LibraryFileBackup.remapFontEntries(entries, mapOf("old" to "new")))
    }
}
