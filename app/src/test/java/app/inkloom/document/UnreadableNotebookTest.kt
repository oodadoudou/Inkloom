package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipInputStream

class UnreadableNotebookTest {
    private val root = Files.createTempDirectory("inkloom-unreadable").toFile()
    private val assets = File(root, "document-assets").apply { mkdirs() }

    @After fun clean() { root.deleteRecursively() }

    private fun checkpoint(document: InkDocument) = File(root, "documents/${document.id}.json")
    private fun saved(document: InkDocument): File { FileDocumentStore(root).save(document); return checkpoint(document) }
    private fun entries(source: UnreadableNotebookSource): Map<String, ByteArray> {
        val bytes = ByteArrayOutputStream().also { UnreadableNotebookExport(assets).write(source, it) }.toByteArray()
        return ZipInputStream(ByteArrayInputStream(bytes)).use { zip -> generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes() } }
    }
    /** A phone's path, so the test does not depend on how this computer writes paths. */
    private fun path(name: String) = "/data/user/0/app.inkloom/files/document-assets/$name"

    @Test fun `a cut-off notebook still tells its title, and is called damaged`() {
        val file = saved(InkDocument(title = "Notes \"A\" \u7b14\u8bb0", pages = listOf(InkPage(title = "Page title"))))
        file.writeBytes(file.readBytes().let { it.copyOf(it.size - 20) })
        val found = FileDocumentStore(root).unreadableNotebooks().single()
        assertEquals("Notes \"A\" \u7b14\u8bb0", found.title)
        assertEquals(UnreadableReason.DAMAGED, found.reason)
        assertEquals(file.length(), found.bytes)
        assertTrue(found.detail.isNotBlank())
    }

    @Test fun `a file with nothing left in it is listed without a title`() {
        File(root, "documents").mkdirs()
        File(root, "documents/lost.json").writeText("")
        val found = FileDocumentStore(root).unreadableNotebooks().single()
        assertEquals("lost", found.id)
        assertNull(found.title)
        assertEquals(UnreadableReason.DAMAGED, found.reason)
    }

    @Test fun `a notebook from a newer version says so`() {
        val file = saved(InkDocument(title = "Future"))
        file.writeText(file.readText().replace("\"schemaVersion\":5", "\"schemaVersion\":99"))
        assertEquals(UnreadableReason.NEWER_VERSION, FileDocumentStore(root).unreadableNotebooks().single().reason)
    }

    @Test fun `deleting an unreadable notebook leaves the others and lets cleanup run again`() {
        val kept = InkDocument(title = "Kept")
        val lost = InkDocument(title = "Lost", pages = listOf(InkPage(title = "One")))
        saved(kept)
        FileDocumentStore(root).apply { save(lost); replacePage(lost.id, lost.pages[0].copy(title = "Inked"), 42L) }
        checkpoint(lost).writeText("broken")
        val store = FileDocumentStore(root)
        assertEquals(1, store.unreadableSource(lost.id)?.journal?.size)
        assertTrue(store.deletePermanently(lost.id))
        assertFalse(store.hasUnreadableCheckpoints())
        assertNull(store.unreadableSource(lost.id))
        assertFalse(checkpoint(lost).exists())
        assertEquals(listOf(kept.id), FileDocumentStore(root).list().map { it.id })
    }

    @Test fun `an export opens as a package once a version can read it, with the pictures it names`() {
        val hash = "ab".repeat(32)
        File(assets, "cover.png").writeText("cover")
        File(assets, "pixel-tiles/manifests").mkdirs()
        File(assets, "pixel-tiles/blobs").mkdirs()
        File(assets, "pixel-tiles/manifests/m.surface.json").writeText("{\"tiles\":[\"$hash\"]}")
        File(assets, "pixel-tiles/blobs/$hash.tile").writeText("ink")
        val document = InkDocument(title = "Future", coverImagePath = path("cover.png"),
            colorScratchPath = path("pixel-tiles/manifests/m.surface.json"))
        val file = saved(document)
        val original = file.readBytes()
        val exported = entries(UnreadableNotebookSource(file, "too new", emptyList()))
        val opened = DocumentCheckpointCodec.decode(exported.getValue("manifest.json").decodeToString())
        assertEquals("assets/cover.png", opened.coverImagePath)
        assertEquals("pixel-tiles/manifests/m.surface.json", opened.colorScratchPath)
        assertEquals("cover", exported.getValue("assets/cover.png").decodeToString())
        assertEquals("ink", exported.getValue("pixel-tiles/blobs/$hash.tile").decodeToString())
        assertArrayEquals(original, exported.getValue("assets/unreadable-notebook/document.json"))
        assertEquals("too new", exported.getValue("assets/unreadable-notebook/reason.txt").decodeToString())
    }

    @Test fun `a damaged notebook is exported as it is and never passes for a sound one`() {
        val file = saved(InkDocument(title = "Damaged", coverImagePath = path("../../outside.png")))
        File(root, "outside.png").writeText("private")
        file.writeText(file.readText().replace("Damaged", "Dbmaged"))
        val exported = entries(UnreadableNotebookSource(file, "checksum", listOf("line")))
        assertThrows(IllegalArgumentException::class.java) { DocumentCheckpointCodec.decode(exported.getValue("manifest.json").decodeToString()) }
        assertEquals("line\n", exported.getValue("assets/unreadable-notebook/journal.jsonl").decodeToString())
        assertTrue(exported.keys.none { "outside" in it })
    }
}
