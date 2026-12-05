package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class PageSpreadsTest {
    private fun pages(vararg spread: Boolean) = spread.mapIndexed { i, s -> InkPage(id = "p$i", title = "P$i", spread = s) }

    @Test fun spreadsCountAsTwoPageNumbers() {
        val pages = pages(false, true, false)
        assertEquals(listOf(0, 1, 3), pages.indices.map { PageSpreads.slotIndex(pages, it) })
        assertEquals(listOf("1", "2–3", "4"), pages.indices.map { PageSpreads.label(pages, it) })
        assertEquals(listOf(0, 1, 1, 2, null), (0..4).map { PageSpreads.pageAtSlot(pages, it) })
        assertEquals("p1", PageNumberLookup.resolve(pages, "3"))
        assertEquals("p2", PageNumberLookup.resolve(pages, "4"))
        assertEquals("2–3", PageNumberLookup.label(pages, 1))
    }

    @Test fun leftBoundBooksOpenOnTheRight() {
        val openings = PageSpreads.openings(pages(false, false, false, false), ComicBinding.LEFT, firstPageLeft = false)
        assertEquals(listOf(SpreadOpening(null, 0), SpreadOpening(1, 2), SpreadOpening(3, null)), openings)
    }

    @Test fun mangaReadsRightToLeftFromALeftFirstPage() {
        // Right binding with the first page on the left: 0 alone on the left, then 1 on the right of 2.
        val openings = PageSpreads.openings(pages(false, false, false), ComicBinding.RIGHT, firstPageLeft = true)
        assertEquals(listOf(SpreadOpening(0, null), SpreadOpening(2, 1)), openings)
        assertTrue(openings.all { opening -> listOfNotNull(opening.left).all { ComicPageLayout.isLeftPage(ComicSetup(100f, 100f,
            safe = ComicMargins(1f, 1f, 1f, 1f), binding = ComicBinding.RIGHT), it) } })
    }

    @Test fun aSpreadFillsOneOpeningEvenWhenItWouldStraddleTwo() {
        val aligned = PageSpreads.openings(pages(false, true, false), ComicBinding.LEFT, firstPageLeft = false)
        assertEquals(listOf(SpreadOpening(null, 0), SpreadOpening(1, 1), SpreadOpening(2, null)), aligned)
        val pushed = PageSpreads.openings(pages(true, false), ComicBinding.LEFT, firstPageLeft = false)
        assertEquals("a first-page spread waits for the first full opening", listOf(SpreadOpening(0, 0), SpreadOpening(1, null)), pushed)
    }

    @Test fun onlyNeighbouringPlainPagesCombine() {
        // Openings: [–, p0], [p1, p2], [p3 spread], [p4, –].
        val document = InkDocument(title = "Book", pages = pages(false, false, false, true, false))
        assertNull(PageSpreads.combineProblem(document, "p1", "p2"))
        assertEquals("p2", PageSpreads.partner(document, "p1"))
        assertNull(PageSpreads.partner(document, "p2"))
        assertEquals(SpreadProblem.NOT_ADJACENT, PageSpreads.combineProblem(document, "p1", "p4"))
        assertEquals(SpreadProblem.ALREADY_SPREAD, PageSpreads.combineProblem(document, "p2", "p3"))
        val cropped = document.copy(pages = document.pages.mapIndexed { i, p -> if (i == 2) p.copy(crop = PageCrop(left = .1f)) else p })
        assertEquals(SpreadProblem.CROPPED, PageSpreads.combineProblem(cropped, "p1", "p2"))
        val pdf = document.copy(pages = document.pages.mapIndexed { i, p -> if (i == 2) p.copy(background = PageBackground.Pdf("a.pdf", 0)) else p })
        assertEquals(SpreadProblem.BACKGROUND, PageSpreads.combineProblem(pdf, "p1", "p2"))
        val taller = document.copy(pages = document.pages.mapIndexed { i, p -> if (i == 2) p.copy(height = p.height + 10f) else p })
        assertEquals(SpreadProblem.SIZE, PageSpreads.combineProblem(taller, "p1", "p2"))
    }

    @Test fun bindingDecidesWhichPageGoesLeft() {
        val document = InkDocument(title = "Book", pages = pages(false, false))
        assertEquals("p0" to "p1", PageSpreads.sides(document, "p1", "p0").let { it.first.id to it.second.id })
        val manga = document.copy(comic = ComicSetup(100f, 100f, safe = ComicMargins(1f, 1f, 1f, 1f), binding = ComicBinding.RIGHT))
        assertEquals("p1" to "p0", PageSpreads.sides(manga, "p0", "p1").let { it.first.id to it.second.id })
    }

    @Test fun mergingMovesTheRightPageOnTopWithNewIds() {
        val folder = InkLayer(id = "f", name = "Frame", role = LayerRole.FOLDER, frame = FrameBorder(listOf(FrameGeometry.rectangle(.1f, .1f, .9f, .9f))))
        val child = InkLayer(id = "c", name = "Child", parentId = "f")
        val border = InkLayer(id = "b", name = "Border", parentId = "f", frameBorderOf = "f")
        val text = PageElement.Text(id = "t", x = .5f, y = .5f, text = "Hi", layerId = "c")
        val left = InkPage(id = "L", title = "Left", tags = listOf("a"))
        val right = InkPage(id = "R", title = "Right", tags = listOf("a", "b"), bookmarked = true,
            layers = defaultInkLayers() + listOf(folder, child, border), elements = listOf(text))
        var n = 0
        val spread = PageSpreads.merged(left, right, id = "L", title = "Left", customNumber = "7") { "n${n++}" }
        assertTrue(spread.spread)
        assertEquals(listOf("background", "ink", "n0", "n1", "n2", "n3"), spread.layers.map { it.id })
        val ids = right.layers.drop(1).map { it.id }.zip(spread.layers.drop(2).map { it.id }).toMap()
        assertEquals(ids["f"], spread.layers.first { it.name == "Child" }.parentId)
        assertEquals(ids["f"], spread.layers.first { it.name == "Border" }.frameBorderOf)
        assertEquals(PageElement.Text(id = "t", x = .5f, y = .5f, text = "Hi", layerId = ids.getValue("c")), spread.elements.single())
        assertEquals(listOf("a", "b"), spread.tags)
        assertTrue(spread.bookmarked)
        assertEquals("7", spread.customNumber)
    }

    @Test fun framesMoveWithTheContentAndSplitHalvesDropFramesOutsideThem() {
        val frames = FrameBorder(listOf(FrameGeometry.rectangle(.1f, .1f, .4f, .9f), FrameGeometry.rectangle(.6f, .1f, .9f, .9f)))
        val folder = InkLayer(id = "f", name = "Frame", role = LayerRole.FOLDER, frame = frames)
        val gradient = InkLayer(id = "g", name = "Gradient", generator = LayerGenerator.Gradient(GradientDefinition(stops = listOf(GradientColorStop(0f, 0xFF000000), GradientColorStop(1f, 0xFFFFFFFF))), startX = .2f, endX = .8f))
        val page = InkPage(layers = listOf(folder, InkLayer(id = "fb", name = "Border", parentId = "f", frameBorderOf = "f"), gradient))
        val shifted = PageSpreads.shiftedX(page, .5f, .5f)
        assertEquals(.55f, shifted.layers[0].frame!!.frames[0].x(0), 1e-5f)
        assertEquals(.6f, (shifted.layers[2].generator as LayerGenerator.Gradient).startX, 1e-5f)
        // The left half of a spread: x doubles; the right frame lands past the page edge and is dropped.
        val half = PageSpreads.trimmed(PageSpreads.shiftedX(page, 2f, 0f))
        assertEquals(1, half.layers[0].frame!!.frames.size)
        val rightOnly = PageSpreads.trimmed(PageSpreads.shiftedX(page.copy(layers = listOf(folder.copy(frame = frames.copy(frames = frames.frames.take(1))),
            page.layers[1])), 2f, -1f))
        assertNull("a folder left without frames becomes a plain folder", rightOnly.layers.single().frame)
    }

    @Test fun halvesShareTheBleedAtTheFold() {
        val (left, right) = PageSpreads.halfCrops(1000f, 40f)
        assertEquals(.52f, left.right, 1e-5f)
        assertEquals(.48f, right.left, 1e-5f)
        val document = InkDocument(title = "Book", pages = listOf(InkPage(id = "s", width = 1000f, spread = true)))
        assertEquals(listOf(PageCrop(right = .5f), PageCrop(left = .5f)), PageSpreads.exportPages(document, document.pages[0]).map { it.crop })
        val manga = document.copy(comic = ComicSetup(100f, 100f, 0f, ComicMargins(1f, 1f, 1f, 1f), binding = ComicBinding.RIGHT))
        assertEquals("right to left reads the right half first", PageCrop(left = .5f), PageSpreads.exportPages(manga, manga.pages[0]).first().crop)
    }

    @Test fun spreadsCarryBothPageNumbersAndCountAsTwo() {
        val setup = ComicSetup(100f, 200f, 5f, ComicMargins(top = 10f, bottom = 20f, inner = 15f, outer = 5f))
        // At 25.4 dpi a millimetre is a pixel: one page is 110 wide, a spread 210.
        fun page(id: String, spread: Boolean = false) = InkPage(id = id, width = if (spread) 210f else 110f, height = 210f, dpi = 25.4f, spread = spread)
        val document = InkDocument(title = "Comic", pages = listOf(page("a"), page("b", spread = true), page("c")), comic = setup)
        val numbers = ComicPageNumbers.stamped(document, document.pages[1]).elements.filterIsInstance<PageElement.Text>()
        assertEquals(listOf("2", "3"), numbers.map { it.text })
        assertEquals(2, numbers.map { it.id }.distinct().size)
        // Left binding: page 2 is the left half, numbered at its outer (left) safe edge.
        assertEquals(5f + 5f, numbers[0].x * 210f, 1e-3f)
        assertEquals("4", (ComicPageNumbers.stamped(document, document.pages[2]).elements.single() as PageElement.Text).text)
        val guides = requireNotNull(ComicPageLayout.guides(document, document.pages[1]))
        assertEquals(.5f, requireNotNull(guides.fold), 1e-4f)
        assertEquals(5f / 210f, guides.trim.left, 1e-4f); assertEquals(205f / 210f, guides.trim.right, 1e-4f)
        assertTrue(requireNotNull(guides.secondSafe).left > guides.safe.right)
    }

    @Test fun batchExportCanSplitSpreads() {
        val directory = File.createTempFile("spreads", "").also { it.delete(); it.mkdirs() }
        try {
            val document = InkDocument(title = "Book", pages = listOf(InkPage(id = "a", title = "A"), InkPage(id = "s", title = "S", width = 3200f, spread = true)))
            fun entries(split: Boolean): Map<String, String> {
                val output = ByteArrayOutputStream()
                PageBatchExport(directory) { page, file, _ -> file.writeText("${page.title}:${page.crop.left}") }
                    .write(document, output, PageRasterExportOptions(splitSpreads = split))
                val found = mutableMapOf<String, String>()
                ZipInputStream(ByteArrayInputStream(output.toByteArray())).use { zip ->
                    while (true) { val entry = zip.nextEntry ?: break; found[entry.name] = zip.readBytes().decodeToString() }
                }
                return found
            }
            assertEquals(mapOf("001.png" to "A:0.0", "002.png" to "S:0.0", "003.png" to "S:0.5"), entries(split = true))
            assertEquals(2, entries(split = false).size)
        } finally { directory.deleteRecursively() }
    }
}
