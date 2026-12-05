package app.inkloom.document

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoBackupServiceTest {
    @Test fun filesChangedBeforeAKillAreStillBackedUpAfterIt() = withRoot { root ->
        val export: (InkDocument, java.io.OutputStream) -> Unit = { written, output -> output.write(written.title.toByteArray()) }
        AutoBackupService(root, export).markChanged("doc")
        // The app is killed before the next run; the next start still knows the file changed.
        val restarted = AutoBackupService(root, export)
        assertEquals(setOf("doc"), restarted.pending)
        assertEquals(1, restarted.backUpChanged({ InkDocument(id = "doc", title = "Story") }, keep = 2).size)
        assertTrue(AutoBackupService(root, export).pending.isEmpty())
    }

    private fun withRoot(block: (File) -> Unit) {
        val root = Files.createTempDirectory("auto-backup").toFile()
        try { block(root) } finally { root.deleteRecursively() }
    }

    @Test fun onlyChangedFilesAreBackedUpAndTheNewestGenerationsKept() = withRoot { root ->
        val document = InkDocument(id = "doc", title = "Story")
        val other = InkDocument(id = "other", title = "Untouched")
        val library = mapOf(document.id to document, other.id to other)
        val service = AutoBackupService(root) { written, output -> output.write(written.title.toByteArray()) }
        var clock = 1_000L
        repeat(5) {
            service.markChanged("doc")
            service.backUpChanged(library::get, keep = 3, now = { clock++ })
        }
        assertTrue("nothing changed since", service.backUpChanged(library::get, keep = 3).isEmpty())
        val backups = service.list()
        assertEquals(listOf(1_004L, 1_003L, 1_002L), backups.map { it.createdAt })
        assertTrue(backups.all { it.documentId == "doc" && it.title == "Story" && it.file.readText() == "Story" })
    }

    @Test fun aFailedBackupLeavesNoFileAndIsTriedAgain() = withRoot { root ->
        val document = InkDocument(id = "doc", title = "Story")
        var fail = true
        val errors = mutableListOf<String>()
        val service = AutoBackupService(root) { _, output -> output.write(1); if (fail) error("disk full") }
        service.markChanged("doc")
        assertTrue(service.backUpChanged({ document }, keep = 2, onError = { id, _ -> errors += id }).isEmpty())
        assertEquals(listOf("doc"), errors)
        assertTrue(service.list().isEmpty())
        assertTrue(root.resolve("doc").listFiles().orEmpty().none { it.name.endsWith(".part") })
        assertEquals(setOf("doc"), service.pending)
        fail = false
        assertEquals(1, service.backUpChanged({ document }, keep = 2).size)
        assertTrue(service.pending.isEmpty())
    }

    @Test fun deletedFilesAreForgottenAndTrashedOnesWait() = withRoot { root ->
        val service = AutoBackupService(root) { _, output -> output.write(1) }
        service.markChanged("gone")
        service.markChanged("trashed")
        val trashed = InkDocument(id = "trashed", title = "T", trashedAt = 5L)
        assertTrue(service.backUpChanged({ id -> trashed.takeIf { it.id == id } }, keep = 1).isEmpty())
        assertEquals(setOf("trashed"), service.pending)
    }

    @Test fun deletingTheLastBackupRemovesItsFolder() = withRoot { root ->
        val service = AutoBackupService(root) { _, output -> output.write(1) }
        val entry = service.backUp(InkDocument(id = "doc", title = "A"), keep = 2, now = 7L)
        val second = service.backUp(InkDocument(id = "doc", title = "A"), keep = 2, now = 7L)
        assertEquals("same instant still gets its own file", 8L, second.createdAt)
        assertTrue(service.delete(entry))
        assertTrue(root.resolve("doc").exists())
        assertTrue(service.delete(second))
        assertFalse(root.resolve("doc").exists())
    }

    @Test(expected = IllegalArgumentException::class) fun aFileOutsideTheBackupsCannotBeDeleted() = withRoot { root ->
        val service = AutoBackupService(root) { _, output -> output.write(1) }
        service.delete(AutoBackupEntry("doc", "A", 1L, File(root, "elsewhere.zip")))
    }

    @Test fun aBackupCutShortByAKillIsClearedByTheNext() = withRoot { root ->
        // The app killed while writing a backup leaves its part-written file behind; the next backup clears it.
        root.resolve("doc").mkdirs()
        val stale = root.resolve("doc/5.zip.part").apply { writeBytes(ByteArray(1000)) }
        val service = AutoBackupService(root) { written, output -> output.write(written.title.toByteArray()) }
        service.backUp(InkDocument(id = "doc", title = "Story"), keep = 2, now = 9L)
        assertFalse(stale.exists())
    }
}
