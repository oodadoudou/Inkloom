package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Gap 20: materials, imported fonts and Sub view images travel with the library backup. */
class LibraryBackupMaterialsTest {
    /** The smallest bytes FontFileReader accepts: a TrueType header with no tables. */
    private val font = byteArrayOf(0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)

    @Test fun materialsFontsAndReferenceImagesRoundTrip() {
        val source = Files.createTempDirectory("backup-materials-source").toFile()
        val target = Files.createTempDirectory("backup-materials-target").toFile()
        try {
            val picture = File(source, "document-assets/tree.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(5, 6, 7)) }
            val tree = Material(name = "Tree", kind = MaterialKind.IMAGE, imageAssetPath = picture.absolutePath, imageWidth = 3, imageHeight = 1,
                folder = "Nature", tags = listOf("green"))
            val tone = Material(name = "Dots", kind = MaterialKind.TONE, generator = LayerGenerator.Tone(density = .2f))
            val imported = FontLibrary(source).add("Hand", font)
            val caption = PageElement.Text(x = .1f, y = .1f, text = "Hi", fontFamily = TextFonts.IMPORTED + imported.id)
            val words = Material(name = "Hi", kind = MaterialKind.TEXT, elements = listOf(caption))
            ReferenceImageStore(source).add("Pose", "png", ByteArrayInputStream(byteArrayOf(8, 9)))
            val document = InkDocument(id = "d", title = "Notes", pages = listOf(InkPage(elements = listOf(caption))))
            // The target device already has a different font, so the restored one gets a new ID.
            FontLibrary(target).add("Other", font + byteArrayOf(0))

            val bytes = ByteArrayOutputStream().also {
                LibraryBackupService(source).export(listOf(document), emptyList(), emptyList(), it, materials = listOf(tree, tone, words))
            }.toByteArray()
            val restored = LibraryBackupService(target).restore(ByteArrayInputStream(bytes))

            assertEquals(listOf("Tree", "Dots", "Hi"), restored.materials.map { it.name })
            assertTrue(restored.materials.none { it.id in setOf(tree.id, tone.id, words.id) })
            val newTree = restored.materials.first()
            assertEquals("Nature", newTree.folder); assertEquals(listOf("green"), newTree.tags)
            assertTrue(File(newTree.imageAssetPath!!).readBytes().contentEquals(byteArrayOf(5, 6, 7)))
            assertEquals(LayerGenerator.Tone(density = .2f), restored.materials[1].generator)
            assertEquals(1, restored.fonts)
            val restoredFont = FontLibrary(target).list().single { it.name == "Hand" }
            assertNotEquals(imported.id, restoredFont.id)
            val restoredCaption = restored.documents.single().pages.single().elements.single() as PageElement.Text
            assertEquals(TextFonts.IMPORTED + restoredFont.id, restoredCaption.fontFamily)
            assertEquals(TextFonts.IMPORTED + restoredFont.id, (restored.materials[2].elements.single() as PageElement.Text).fontFamily)
            assertEquals(1, restored.referenceImages)
            val pose = ReferenceImageStore(target).list().single()
            assertTrue(ReferenceImageStore(target).file(pose).readBytes().contentEquals(byteArrayOf(8, 9)))

            // Restoring again reuses the font and the Sub view image instead of adding copies.
            val again = LibraryBackupService(target).restore(ByteArrayInputStream(bytes))
            assertEquals(0, again.referenceImages)
            assertEquals(2, FontLibrary(target).list().size)
            assertEquals(1, ReferenceImageStore(target).list().size)
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }

    @Test fun aBackupFromBeforeMaterialsStillRestores() {
        val root = Files.createTempDirectory("backup-old-format").toFile()
        try {
            val manifest = """
                {"formatVersion": 5, "engineVersion": 5, "exportedAt": 1,
                 "documents": [{"id": "old", "title": "Old notes", "pages": [{"id": "p"}]}],
                 "folders": [], "brushes": [], "brushGroups": []}
            """.trimIndent()
            val bytes = ByteArrayOutputStream().also { ZipOutputStream(it).use { zip ->
                zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest.encodeToByteArray()); zip.closeEntry()
            } }.toByteArray()
            val restored = LibraryBackupService(root).restore(ByteArrayInputStream(bytes))
            assertEquals(listOf("Old notes"), restored.documents.map { it.title })
            assertEquals(emptyList<Material>(), restored.materials)
            assertEquals(0, restored.fonts); assertEquals(0, restored.referenceImages)
        } finally { root.deleteRecursively() }
    }

    @Test fun aDamagedMaterialCanBeSkippedOnRecovery() {
        val source = Files.createTempDirectory("backup-material-damaged").toFile()
        val target = Files.createTempDirectory("backup-material-damaged-target").toFile()
        try {
            val picture = File(source, "document-assets/a.png").apply { parentFile!!.mkdirs(); writeBytes(byteArrayOf(1)) }
            val image = Material(name = "Broken", kind = MaterialKind.IMAGE, imageAssetPath = picture.absolutePath, imageWidth = 1, imageHeight = 1)
            val tone = Material(name = "Tone", kind = MaterialKind.TONE, generator = LayerGenerator.Fill())
            val valid = ByteArrayOutputStream().also { LibraryBackupService(source).export(emptyList(), emptyList(), emptyList(), it, materials = listOf(image, tone)) }.toByteArray()
            val rewritten = ByteArrayOutputStream()
            ZipInputStream(ByteArrayInputStream(valid)).use { input -> ZipOutputStream(rewritten).use { output ->
                generateSequence { input.nextEntry }.filterNot { it.name.startsWith("document-assets/") }.forEach { entry ->
                    output.putNextEntry(ZipEntry(entry.name)); output.write(input.readBytes()); output.closeEntry()
                }
            } }
            val failed = runCatching { LibraryBackupService(target).restore(ByteArrayInputStream(rewritten.toByteArray())) }
            assertTrue(failed.exceptionOrNull() is LibraryBackupIntegrityException)
            val recovered = LibraryBackupService(target).restore(ByteArrayInputStream(rewritten.toByteArray()), recoverIntactItems = true)
            assertEquals(listOf("Tone"), recovered.materials.map { it.name })
            assertEquals(1, recovered.skippedItems.size)
        } finally { source.deleteRecursively(); target.deleteRecursively() }
    }
}
