package app.inkloom.document

import java.nio.file.Files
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
