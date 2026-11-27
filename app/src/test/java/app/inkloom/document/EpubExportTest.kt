package app.inkloom.document

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

/** Fixed-layout EPUB structure: mimetype first and stored, container, OPF, nav, NCX and spine. */
class EpubExportTest {
    private val manga = ComicSetup(182f, 257f, safe = ComicMargins(10f, 10f, 10f, 10f), binding = ComicBinding.RIGHT,
        numbers = PageNumbering(show = false))

    private fun book(document: InkDocument, options: EpubExportOptions): Pair<ByteArray, Map<String, ByteArray>> {
        val directory = File.createTempFile("epub", "").also { it.delete(); it.mkdirs() }
        try {
            val out = ByteArrayOutputStream()
            EpubExport(directory) { page, file, pageOptions ->
                assertEquals(options.format, pageOptions.format); assertTrue(pageOptions.includeBackground)
                file.writeText("image ${page.id} ${pageOptions.width}x${pageOptions.height}")
            }.write(document, out, options)
            assertTrue(directory.listFiles().isNullOrEmpty())
            val entries = linkedMapOf<String, ByteArray>()
            ZipInputStream(out.toByteArray().inputStream()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entries[it.name] = zip.readAllBytes() }
            }
            return out.toByteArray() to entries
        } finally { directory.deleteRecursively() }
    }

    private fun xml(bytes: ByteArray): Document = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        .newDocumentBuilder().parse(bytes.inputStream())

    private fun Document.elements(name: String): List<Element> =
        getElementsByTagNameNS("*", name).let { list -> List(list.length) { list.item(it) as Element } }

    @Test fun mimetypeIsTheFirstEntryStoredWithoutExtraField() {
        val document = InkDocument(title = "Notes", pages = List(2) { InkPage(width = 300f, height = 400f) })
        val (bytes, entries) = book(document, EpubExportOptions("Notes"))
        // Local header: signature, method 0 (stored), name "mimetype", no extra field, then the type itself.
        assertArrayEquals(byteArrayOf(0x50, 0x4b, 3, 4), bytes.copyOfRange(0, 4))
        assertEquals(0, bytes[8].toInt() or (bytes[9].toInt() shl 8))
        assertEquals(8, bytes[26].toInt()); assertEquals(0, bytes[28].toInt() or (bytes[29].toInt() shl 8))
        assertEquals("mimetype", String(bytes, 30, 8, Charsets.US_ASCII))
        assertEquals(EpubPackage.MIMETYPE, String(bytes, 38, 20, Charsets.US_ASCII))
        assertEquals("mimetype", entries.keys.first())
        val container = xml(entries.getValue("META-INF/container.xml"))
        assertEquals(EpubPackage.OPF, container.elements("rootfile").single().getAttribute("full-path"))
        assertTrue(entries.keys.containsAll(listOf(EpubPackage.OPF, "OEBPS/nav.xhtml", "OEBPS/toc.ncx",
            "OEBPS/pages/p001.xhtml", "OEBPS/pages/p002.xhtml", "OEBPS/images/p001.jpg", "OEBPS/images/p002.jpg")))
        // Every XML file is well formed.
        entries.filterKeys { it.endsWith(".xhtml") || it.endsWith(".opf") || it.endsWith(".ncx") || it.endsWith(".xml") }.values.forEach(::xml)
    }

    @Test fun opfIsFixedLayoutWithMetadataCoverAndSpineInOrder() {
        val document = InkDocument(id = "7f1e2b44-0000-4000-8000-000000000001", title = "Notes", pages = List(3) { InkPage(width = 300f, height = 400f) })
        val (_, entries) = book(document, EpubExportOptions("Tom & Jerry <1>", author = "A. Author", height = 1600))
        val opf = xml(entries.getValue(EpubPackage.OPF))
        assertEquals("3.0", opf.documentElement.getAttribute("version"))
        assertEquals("Tom & Jerry <1>", opf.elements("title").single().textContent)
        assertEquals("A. Author", opf.elements("creator").single().textContent)
        assertEquals("urn:uuid:7f1e2b44-0000-4000-8000-000000000001", opf.elements("identifier").single().textContent)
        val metas = opf.elements("meta").associate { (it.getAttribute("property").ifEmpty { it.getAttribute("name") }) to (it.textContent.ifEmpty { it.getAttribute("content") }) }
        assertEquals("pre-paginated", metas["rendition:layout"]); assertEquals("landscape", metas["rendition:spread"])
        assertTrue(metas.getValue("dcterms:modified").matches(Regex("\\d{4}-\\d\\d-\\d\\dT\\d\\d:\\d\\d:\\d\\dZ")))
        assertFalse(metas.containsKey("fixed-layout"))
        val items = opf.elements("item").associateBy { it.getAttribute("id") }
        assertEquals("cover-image", items.getValue("cover-image").getAttribute("properties"))
        assertEquals("images/p001.jpg", items.getValue("cover-image").getAttribute("href"))
        assertEquals("nav", items.getValue("nav").getAttribute("properties"))
        val spine = opf.elements("spine").single()
        assertEquals("ltr", spine.getAttribute("page-progression-direction")); assertEquals("ncx", spine.getAttribute("toc"))
        assertEquals(listOf("p001", "p002", "p003"), opf.elements("itemref").map { it.getAttribute("idref") })
        // Pages are 1600 px tall at their aspect, in the viewport and the image request.
        val page = String(entries.getValue("OEBPS/pages/p002.xhtml"))
        assertTrue(page.contains("width=1200, height=1600")); assertTrue(page.contains("src=\"../images/p002.jpg\""))
        assertTrue(String(entries.getValue("OEBPS/images/p002.jpg")).endsWith("1200x1600"))
    }

    @Test fun rightBoundComicsReadRightToLeftWithSidesAndSplitSpreads() {
        val pages = listOf(InkPage(width = 300f, height = 400f), InkPage(width = 300f, height = 400f),
            InkPage(width = 600f, height = 400f, spread = true), InkPage(width = 300f, height = 400f))
        val document = InkDocument(title = "Manga", pages = pages, comic = manga)
        val spine = EpubLayout.spine(document, split = true)
        assertEquals(listOf(0, 1, 2, 2, 3), spine.map { it.pageIndex })
        assertEquals(listOf(0, 1), spine.filter { it.pageIndex == 2 }.map { it.half })
        // A right-bound spread reads its right half first.
        assertEquals(listOf(EpubSide.RIGHT, EpubSide.LEFT), spine.filter { it.pageIndex == 2 }.map { it.side })
        assertTrue(spine.all { it.side != EpubSide.NONE })
        val (_, entries) = book(document, EpubExportOptions("Manga", kindle = true, format = RasterFileFormat.PNG))
        val opf = xml(entries.getValue(EpubPackage.OPF))
        assertEquals("rtl", opf.elements("spine").single().getAttribute("page-progression-direction"))
        val properties = opf.elements("itemref").map { it.getAttribute("properties") }
        assertEquals(5, properties.size)
        assertEquals(listOf("page-spread-right", "page-spread-left"), properties.subList(2, 4))
        val metas = opf.elements("meta").associate { it.getAttribute("name") to it.getAttribute("content") }
        assertEquals("true", metas["fixed-layout"]); assertEquals("horizontal-rl", metas["primary-writing-mode"])
        assertEquals("comic", metas["book-type"]); assertTrue(metas.getValue("original-resolution").matches(Regex("\\d+x2048")))
        assertTrue(entries.containsKey("OEBPS/images/p005.png"))
        val whole = EpubLayout.spine(document, split = false)
        assertEquals(EpubSide.CENTER, whole.single { it.pageIndex == 2 }.side)
    }

    @Test fun navListsCoverAndTitledPagesNestedByOutline() {
        val pages = listOf(InkPage(title = "Page 1"), InkPage(title = "Chapter 1"), InkPage(title = "Scene", outlineLevel = 1),
            InkPage(title = "Page 4"), InkPage(title = "Page 5", bookmarked = true))
        val document = InkDocument(title = "Book", pages = pages)
        val (_, entries) = book(document, EpubExportOptions("Book", height = 1600))
        val nav = xml(entries.getValue("OEBPS/nav.xhtml"))
        val toc = nav.elements("nav").first { it.getAttributeNS("http://www.idpf.org/2007/ops", "type") == "toc" }
        val links = toc.getElementsByTagNameNS("*", "a").let { list -> List(list.length) { (list.item(it) as Element) } }
        assertEquals(listOf("Cover", "Chapter 1", "Scene", "5"), links.map { it.textContent })
        assertEquals("pages/p003.xhtml", links[2].getAttribute("href"))
        // "Scene" sits in a list inside the "Chapter 1" item.
        assertEquals("li", links[2].parentNode.parentNode.parentNode.nodeName)
        val ncx = xml(entries.getValue("OEBPS/toc.ncx"))
        assertEquals(4, ncx.elements("navPoint").size)
        val pageList = nav.elements("nav").first { it.getAttributeNS("http://www.idpf.org/2007/ops", "type") == "page-list" }
        assertEquals(5, pageList.getElementsByTagNameNS("*", "li").length)
    }

    @Test fun jpegPagesFitTheirEncoderBudget() {
        val page = InkPage(width = 4961f, height = 7016f, dpi = 600f)
        val (w, h) = EpubLayout.size(page, null, RasterFileFormat.JPEG)
        assertTrue(w.toLong() * h <= EpubExportOptions.JPEG_MAX_PIXELS)
        assertEquals(4961f / 7016f, w.toFloat() / h, .002f)
        assertEquals(4961 to 7016, EpubLayout.size(page, null, RasterFileFormat.PNG))
    }
}
