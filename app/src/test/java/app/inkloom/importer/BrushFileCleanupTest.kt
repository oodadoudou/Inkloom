package app.inkloom.importer

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BrushFileCleanupTest {
    @get:Rule val folder = TemporaryFolder()
    private val root get() = folder.root
    private fun file(path: String, bytes: ByteArray = byteArrayOf(1, 0, 2)) = File(root, path).apply { parentFile!!.mkdirs(); writeBytes(bytes) }
    private fun onDevice(path: String) = "/data/user/0/app.inkloom/files/$path"
    private fun unused(vararg preferences: String) = BrushFileCleanup(root) { preferences.asSequence() }.unused()
        .map { it.relativeTo(root).invariantSeparatorsPath }.sorted()

    @Test fun aFileGoesWhenItsOnlyBrushIsGoneAndStaysWhileAnotherUsesIt() {
        file("brush-sources/aa-Pencil.sut"); file("brush-assets/aa-sut-v9-tip.png"); file("brush-assets/shared-paper.png")
        file("brush-assets/bb-sut-v9-tip-2.png"); file("brush-sources/bb-Ink.sut")
        val ink = """[{"id":"ink","sourcePath":"${onDevice("brush-sources/bb-Ink.sut")}","tipPreviewPaths":["${onDevice("brush-assets/bb-sut-v9-tip-2.png")}"],"grainPreviewPath":"${onDevice("brush-assets/shared-paper.png")}"}]"""
        assertEquals("only what the deleted pencil alone used", listOf("brush-assets/aa-sut-v9-tip.png", "brush-sources/aa-Pencil.sut"), unused(ink))
    }

    @Test fun pathsAreFoundInJsonInsideJsonWithEscapedSlashes() {
        file("brush-assets/tip.png"); file("abr-assets/cc/tip-001.png"); file("abr-assets/cc/tip-002.png"); file("inkloom-brush-assets/dd/asset-1.png")
        val inner = """{\"assetPath\":\"${onDevice("brush-assets/tip.png")}\",\"more\":\"${onDevice("inkloom-brush-assets/dd/asset-1.png")}\"}"""
        val text = """{"v5PresetJson":"$inner","tip":"${onDevice("abr-assets/cc/tip-002.png").replace("/", "\\/")}"}"""
        assertEquals("one image of a set goes without the others", listOf("abr-assets/cc/tip-001.png"), unused(text))
    }

    @Test fun linesInFilesTheirJournalAndTheirBackupsKeepTheBrushTheyWerePaintedWith() {
        listOf("line", "unsaved", "backup", "gone").forEach { file("brush-assets/$it.png") }
        // The name crosses the point where the reader takes its next 64 KB.
        file("documents/a.json", (" ".repeat((1 shl 16) - 40) + "{\"assetPath\":\"${onDevice("brush-assets/line.png")}\"}").toByteArray())
        file("journal.jsonl", "1f2e {\"assetPath\":\"${onDevice("brush-assets/unsaved.png")}\"}\n".toByteArray())
        File(root, "auto-backup/a/1.zip").apply { parentFile!!.mkdirs() }.outputStream().use { out -> ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write("{\"assetPath\":\"${onDevice("brush-assets/backup.png")}\"}".toByteArray()); zip.closeEntry() } }
        assertEquals(listOf("brush-assets/gone.png"), unused())
    }

    @Test fun otherFoldersAndNamesNoImportGivesAreLeftAlone() {
        file("document-assets/picture.png"); file("procreate-resource-pack/paper.png"); file("brush-materials/mine.png"); file("brush-sources/我的.png")
        assertTrue(unused().isEmpty())
    }
}
