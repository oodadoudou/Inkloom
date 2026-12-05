package app.inkloom.document

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TruncatedLibraryBackupTest {
    @Test fun aCutOffBackupOffersRecoveryAndGivesBackTheIntactNotebooks() {
        val source = Files.createTempDirectory("cut-backup-source").toFile()
        val target = Files.createTempDirectory("cut-backup-target").toFile()
        try {
            val random = java.util.Random(7)
            val documents = (1..4).map { n ->
                val cover = File(source, "document-assets/cover-$n.png").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(200_000).also(random::nextBytes)) }
                InkDocument(title = "Notebook $n", coverImagePath = cover.absolutePath)
            }
            val whole = ByteArrayOutputStream().also { LibraryBackupService(source).export(documents, emptyList(), emptyList(), it) }.toByteArray()
            // An interrupted copy: the last part of the file is missing.
            val cut = whole.copyOf(whole.size * 7 / 10)
            try {
                LibraryBackupService(target).restore(ByteArrayInputStream(cut))
                fail("A cut-off backup must not restore as if whole")
            } catch (expected: LibraryBackupIntegrityException) { }
            val recovered = LibraryBackupService(target).restore(ByteArrayInputStream(cut), recoverIntactItems = true)
            assertTrue(recovered.documents.isNotEmpty())
            assertTrue(recovered.documents.size < documents.size)
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }
}
