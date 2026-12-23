package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentKindsTest {
    private fun notebook(pages: Int) = InkDocument(title = "Sketches", folderId = "f1", tags = listOf("ink"),
        pages = List(pages) { InkPage(title = "Page ${it + 1}") })

    @Test fun picturesAreOnePlainPageOfTheirSize() {
        val pixel = DocumentKinds.picture("Hero", DocumentKind.PIXEL, 32, 48, PaperColorCatalog.WHITE)
        assertEquals(DocumentKind.PIXEL, pixel.kind)
        assertEquals(1, pixel.pages.size)
        assertEquals(32f, pixel.pages.single().width); assertEquals(48f, pixel.pages.single().height)
        assertEquals(PaperPattern.PLAIN, (pixel.pages.single().background as PageBackground.Paper).pattern)
        val canvas = DocumentKinds.picture(" ", DocumentKind.CANVAS, 2480, 3508, PaperColorCatalog.WARM_IVORY)
        assertEquals("Untitled", canvas.title)
        assertEquals(PaperColorCatalog.WARM_IVORY, (canvas.pages.single().background as PageBackground.Paper).colorArgb)
    }

    @Test fun theUsualLessonSizesAreAmongTheCanvasPresets() {
        val sizes = DocumentKinds.canvasPresets.map { Triple(it.width, it.height, it.dpi) }
        assertTrue(sizes.any { it.first == 1000 && it.second == 1000 })
        assertTrue(sizes.any { it.first == 1500 && it.second == 1500 })
        assertTrue(Triple(2480, 3508, 300) in sizes)
        assertTrue(Triple(4000, 3000, 300) in sizes)
    }

    @Test fun pictureSizesAreBoundedPerKind() {
        assertThrows(IllegalArgumentException::class.java) { DocumentKinds.picture("x", DocumentKind.PIXEL, 2048, 64, PaperColorCatalog.WHITE) }
        assertThrows(IllegalArgumentException::class.java) { DocumentKinds.picture("x", DocumentKind.CANVAS, 16, 64, PaperColorCatalog.WHITE) }
        assertThrows(IllegalArgumentException::class.java) { DocumentKinds.picture("x", DocumentKind.NOTEBOOK, 64, 64, PaperColorCatalog.WHITE) }
        assertThrows(IllegalArgumentException::class.java) { DocumentKinds.picture("x", DocumentKind.PIXEL, 64, 64, 0x00FFFFFF) }
    }

    @Test fun onlyAMultiPageNotebookBecomingAPictureAsksToSplit() {
        assertTrue(DocumentKinds.asksToSplit(notebook(3), DocumentKind.CANVAS))
        assertTrue(DocumentKinds.asksToSplit(notebook(3), DocumentKind.PIXEL))
        assertFalse(DocumentKinds.asksToSplit(notebook(1), DocumentKind.CANVAS))
        assertFalse(DocumentKinds.asksToSplit(notebook(3).copy(kind = DocumentKind.CANVAS), DocumentKind.PIXEL))
        assertFalse(DocumentKinds.asksToSplit(notebook(3).copy(kind = DocumentKind.CANVAS), DocumentKind.NOTEBOOK))
    }

    @Test fun splittingGivesEveryPageItsOwnFileAndKeepsTheFirst() {
        val source = notebook(3)
        val result = DocumentKinds.switch(source, DocumentKind.CANVAS, split = true, now = 42L) { "Sketches $it" }
        assertEquals(3, result.size)
        assertEquals("the original keeps its id and first page", source.id, result[0].id)
        assertEquals(listOf(source.pages[0]), result[0].pages)
        assertEquals(listOf("Sketches 2", "Sketches 3"), result.drop(1).map { it.title })
        assertEquals(source.pages.drop(1), result.drop(1).map { it.pages.single() })
        assertTrue(result.all { it.kind == DocumentKind.CANVAS && it.folderId == "f1" && it.tags == listOf("ink") })
        assertEquals("new files get new ids", 3, result.map { it.id }.distinct().size)
    }

    @Test fun keepingPagesTogetherIsReversible() {
        val source = notebook(3)
        val picture = DocumentKinds.switch(source, DocumentKind.PIXEL, split = false, now = 7L) { "x" }.single()
        assertEquals(DocumentKind.PIXEL, picture.kind)
        assertEquals("every page kept, marked as pixel art", source.pages.map { it.copy(pixelArt = true) }, picture.pages)
        val back = DocumentKinds.switch(picture, DocumentKind.NOTEBOOK, split = true, now = 8L) { "x" }.single()
        assertEquals(source.pages, back.pages)
        assertEquals(DocumentKind.NOTEBOOK, back.kind)
        assertEquals("no change, no copy", listOf(source), DocumentKinds.switch(source, DocumentKind.NOTEBOOK, true, 9L) { "x" })
    }

    @Test fun filesWrittenBeforeTypesOpenAsNotebooksAndTypesRoundTrip() {
        val pixel = DocumentKinds.picture("Hero", DocumentKind.PIXEL, 32, 32, PaperColorCatalog.WHITE)
        val encoded = DocumentCheckpointCodec.encode(pixel)
        assertEquals(DocumentKind.PIXEL, DocumentCheckpointCodec.decode(encoded).kind)
        val notebook = DocumentCheckpointCodec.encode(notebook(1))
        assertFalse("a notebook writes no type, exactly as before", notebook.contains("\"kind\""))
        assertEquals(DocumentKind.NOTEBOOK, DocumentCheckpointCodec.decode(notebook).kind)
    }

    @Test fun pixelFilesHavePixelArtPagesAndSwitchingSetsOrClearsIt() {
        val pixel = DocumentKinds.picture("Sprite", DocumentKind.PIXEL, 32, 32, 0xFFFFFFFF)
        assertTrue(pixel.pages.single().pixelArt)
        assertFalse(DocumentKinds.picture("Sketch", DocumentKind.CANVAS, 2048, 2048, 0xFFFFFFFF).pages.single().pixelArt)
        val notebook = InkDocument(title = "Notes", pages = List(3) { InkPage(title = "Page ${it + 1}") })
        val switched = DocumentKinds.switch(notebook, DocumentKind.PIXEL, split = true, now = 5L) { "Page $it" }
        assertTrue(switched.all { file -> file.pages.all(InkPage::pixelArt) })
        val back = DocumentKinds.switch(switched.first(), DocumentKind.CANVAS, split = false, now = 6L) { "Page $it" }
        assertFalse(back.single().pages.single().pixelArt)
        // Older files without the field are ordinary pages.
        val decoded = DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(notebook))
        assertFalse(decoded.pages.first().pixelArt)
    }
}
