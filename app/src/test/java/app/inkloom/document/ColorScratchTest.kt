package app.inkloom.document

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorScratchTest {
    private val width = 384
    private val height = 256

    private fun painted() = IntArray(width * height).also { pixels ->
        for (y in 100 until 140) for (x in 50 until 200) pixels[y * width + x] = 0xff2050c0.toInt()
        for (y in 120 until 180) for (x in 150 until 300) pixels[y * width + x] = 0x80601010.toInt()
    }

    @Test fun aPaintedPadComesBackExactlyAndSmall() {
        val pixels = painted()
        val bytes = ColorScratchCodec.encode(width, height, pixels)
        assertArrayEquals(pixels, ColorScratchCodec.decode(bytes, width, height))
        assertTrue("a mostly empty pad is a few KB, not ${bytes.size} bytes", bytes.size < 16 * 1024)
    }

    @Test fun aPadOfAnotherSizeOrAnotherFileIsNotRead() {
        val bytes = ColorScratchCodec.encode(width, height, painted())
        assertNull(ColorScratchCodec.decode(bytes, 256, 256))
        assertNull(ColorScratchCodec.decode("not a pad".encodeToByteArray(), width, height))
        assertNull(ColorScratchCodec.decode(bytes.copyOf(bytes.size / 2), width, height))
    }

    @Test fun aBackupBringsThePadBackPixelForPixel() {
        val source = Files.createTempDirectory("inkloom-scratch-backup").toFile()
        val target = Files.createTempDirectory("inkloom-scratch-restore").toFile()
        try {
            val pixels = painted()
            val pad = File(source, "document-assets/pad.scratch").apply { parentFile!!.mkdirs(); writeBytes(ColorScratchCodec.encode(width, height, pixels)) }
            val documents = listOf(InkDocument(id = "with-pad", title = "Pad", colorScratchPath = pad.absolutePath), InkDocument(id = "plain", title = "Plain"))
            val backup = ByteArrayOutputStream().also { LibraryBackupService(source).export(documents, emptyList(), emptyList(), it) }.toByteArray()

            val restored = LibraryBackupService(target).restore(ByteArrayInputStream(backup))

            val path = requireNotNull(restored.documents.single { it.title == "Pad" }.colorScratchPath)
            assertTrue("the restored pad is the restored library's own file", File(path).canonicalPath.startsWith(target.canonicalPath))
            assertArrayEquals(pixels, ColorScratchCodec.decode(File(path).readBytes(), width, height))
            assertNull(restored.documents.single { it.title == "Plain" }.colorScratchPath)
            // A second backup made from the restored library carries the same pad again.
            val again = ByteArrayOutputStream().also { LibraryBackupService(target).export(restored.documents, emptyList(), emptyList(), it) }.toByteArray()
            val twice = Files.createTempDirectory("inkloom-scratch-restore-2").toFile()
            try {
                val second = LibraryBackupService(twice).restore(ByteArrayInputStream(again)).documents.single { it.title == "Pad" }
                assertArrayEquals(pixels, ColorScratchCodec.decode(File(requireNotNull(second.colorScratchPath)).readBytes(), width, height))
            } finally { twice.deleteRecursively() }
        } finally {
            source.deleteRecursively(); target.deleteRecursively()
        }
    }

    @Test fun aBackupWhosePadWasDamagedIsRefused() {
        val source = Files.createTempDirectory("inkloom-scratch-backup").toFile()
        val target = Files.createTempDirectory("inkloom-scratch-restore").toFile()
        try {
            val pad = File(source, "document-assets/pad.scratch").apply { parentFile!!.mkdirs(); writeBytes(ColorScratchCodec.encode(width, height, painted())) }
            val valid = ByteArrayOutputStream().also {
                LibraryBackupService(source).export(listOf(InkDocument(title = "Pad", colorScratchPath = pad.absolutePath)), emptyList(), emptyList(), it)
            }.toByteArray()
            val damaged = ByteArrayOutputStream()
            var pads = 0
            ZipInputStream(ByteArrayInputStream(valid)).use { input -> ZipOutputStream(damaged).use { output ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    output.putNextEntry(ZipEntry(entry.name))
                    val bytes = input.readBytes()
                    output.write(if (entry.name.endsWith(".scratch")) bytes.copyOf().also { pads++; it[it.size - 1] = (it[it.size - 1] + 1).toByte() } else bytes)
                    output.closeEntry()
                }
            } }
            assertEquals("the backup holds the pad as one file", 1, pads)

            val restore = runCatching { LibraryBackupService(target).restore(ByteArrayInputStream(damaged.toByteArray())) }

            assertTrue("a pad that no longer matches its checksum is not restored", restore.isFailure)
            assertTrue("no part of the damaged pad is left in the library", target.walkTopDown().none { it.isFile && it.extension == "scratch" })
        } finally {
            source.deleteRecursively(); target.deleteRecursively()
        }
    }

    @Test fun theDocumentKeepsItsPadThroughSavingAndAssetCleanup() {
        val root = Files.createTempDirectory("inkloom-scratch").toFile()
        try {
            val old = System.currentTimeMillis() - 10 * 60 * 1_000L
            val pad = root.resolve("pad.scratch").apply { writeBytes(ColorScratchCodec.encode(width, height, painted())); setLastModified(old) }
            val earlier = root.resolve("earlier.scratch").apply { writeBytes(ColorScratchCodec.encode(width, height, IntArray(width * height))); setLastModified(old) }
            val document = InkDocument(title = "Pad", colorScratchPath = pad.absolutePath)
            assertEquals(1, DocumentAssetGarbageCollector.collect(root, listOf(document), PageTemplateLibrary()))
            assertTrue("the pad the file refers to stays", pad.isFile)
            assertFalse("an earlier save of the pad goes", earlier.exists())
            // The file's saved form carries the pad; files saved before pads existed have none.
            val json = Json { ignoreUnknownKeys = true }
            val saved = json.encodeToString(InkDocument.serializer(), document)
            assertEquals(pad.absolutePath, json.decodeFromString(InkDocument.serializer(), saved).colorScratchPath)
            assertNull(json.decodeFromString(InkDocument.serializer(), """{"title":"Old"}""").colorScratchPath)
        } finally {
            root.deleteRecursively()
        }
    }
}
