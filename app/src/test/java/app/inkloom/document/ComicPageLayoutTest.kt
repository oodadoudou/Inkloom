package app.inkloom.document

import app.inkloom.engine.v5.storage.DocumentCheckpointCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicPageLayoutTest {
    private val b5 = ComicPresets.byKey("b5")!!.setup
    private val eps = .01f

    @Test fun millimetresAndPointsBecomePagePixelsAtTheDpi() {
        assertEquals(300f, ComicPageLayout.mmToPx(25.4f, 300f), eps)
        assertEquals(600f, ComicPageLayout.mmToPx(25.4f, 600f), eps)
        assertEquals(37.5f, ComicPageLayout.ptToPx(9f, 300f), eps)
    }

    @Test fun presetPagesAreFinishSizePlusBleedOnEverySide() {
        // B5 182 × 257 mm with 3 mm bleed is 188 × 263 mm.
        assertEquals(2591 to 3624, ComicPageLayout.pageSize(b5, 350f))
        assertEquals(4441 to 6213, ComicPageLayout.pageSize(b5, 600f))
        assertEquals(listOf("b5", "a4", "a5"), ComicPresets.all.map { it.key })
        ComicPresets.all.forEach { preset ->
            assertNull(preset.setup.problem())
            ComicPresets.dpis.forEach { dpi ->
                val (w, h) = ComicPageLayout.pageSize(preset.setup, dpi.toFloat())
                assertTrue("${preset.key} at $dpi fits the canvas cap", w in DocumentKinds.canvasSides && h in DocumentKinds.canvasSides)
            }
        }
        assertEquals("b5", ComicPresets.matching(b5.copy(binding = ComicBinding.RIGHT))?.key)
        assertNull(ComicPresets.matching(b5.copy(bleed = 5f)))
    }

    @Test fun pagesAlternateSidesFromTheFirstPageBinding() {
        val left = b5
        assertFalse("left binding starts on a right-hand page", left.firstPageLeft)
        assertEquals(listOf(false, true, false, true), (0..3).map { ComicPageLayout.isLeftPage(left, it) })
        val right = b5.copy(binding = ComicBinding.RIGHT, firstPageLeft = true)
        assertTrue(ComicSetup(100f, 100f, safe = ComicMargins(1f, 1f, 1f, 1f), binding = ComicBinding.RIGHT).firstPageLeft)
        assertEquals(listOf(true, false, true, false), (0..3).map { ComicPageLayout.isLeftPage(right, it) })
    }

    @Test fun trimIsCentredAndTheSafeAreaMirrorsTheSpineSide() {
        val setup = ComicSetup(100f, 200f, 5f, ComicMargins(top = 10f, bottom = 20f, inner = 15f, outer = 5f))
        val dpi = 25.4f // one pixel per millimetre
        val right = ComicPageLayout.frames(setup, 110f, 210f, dpi, 0)
        assertFalse(right.leftPage)
        assertEquals(ComicRect(5f, 5f, 105f, 205f), right.trim)
        assertEquals(ComicRect(0f, 0f, 110f, 210f), right.bleed)
        // A right-hand page has its spine on the left: the inner margin is on the left.
        assertEquals(ComicRect(20f, 15f, 100f, 185f), right.safe)
        val left = ComicPageLayout.frames(setup, 110f, 210f, dpi, 1)
        assertTrue(left.leftPage)
        assertEquals(ComicRect(10f, 15f, 90f, 185f), left.safe)
        // A larger page keeps the trim in the middle.
        assertEquals(ComicRect(50f, 50f, 150f, 250f), ComicPageLayout.frames(setup, 200f, 300f, dpi, 0).trim)
    }

    @Test fun pageNumbersSitInTheMarginOrBleedAndMirrorByPage() {
        val setup = ComicSetup(100f, 200f, 5f, ComicMargins(top = 10f, bottom = 20f, inner = 15f, outer = 5f))
        val dpi = 25.4f
        fun mark(index: Int, numbers: PageNumbering) = setup.copy(numbers = numbers).let { s ->
            ComicPageLayout.pageNumber(s, ComicPageLayout.frames(s, 110f, 210f, dpi, index), dpi, index, null)!!
        }
        val outer = PageNumbering(edge = PageNumberEdge.BOTTOM, side = PageNumberSide.OUTER, place = PageNumberPlace.INSIDE)
        val rightPage = mark(0, outer)
        assertEquals("1", rightPage.text)
        assertEquals(PageNumberAlign.RIGHT, rightPage.align)
        assertEquals(100f, rightPage.x, eps)
        assertEquals(195f, rightPage.centerY, eps) // between safe bottom 185 and trim bottom 205
        val leftPage = mark(1, outer)
        assertEquals("2", leftPage.text)
        assertEquals(PageNumberAlign.LEFT, leftPage.align)
        assertEquals(10f, leftPage.x, eps)

        val inner = mark(0, outer.copy(side = PageNumberSide.INNER))
        assertEquals(PageNumberAlign.LEFT, inner.align)
        assertEquals(20f, inner.x, eps)
        val centred = mark(1, outer.copy(side = PageNumberSide.CENTER))
        assertEquals(PageNumberAlign.CENTER, centred.align)
        assertEquals(55f, centred.x, eps)

        assertEquals(10f, mark(0, outer.copy(edge = PageNumberEdge.TOP)).centerY, eps) // trim top 5, safe top 15
        assertEquals(2.5f, mark(0, outer.copy(edge = PageNumberEdge.TOP, place = PageNumberPlace.OUTSIDE)).centerY, eps)
        assertEquals(207.5f, mark(0, outer.copy(place = PageNumberPlace.OUTSIDE)).centerY, eps)
        assertEquals(ComicPageLayout.ptToPx(9f, dpi), rightPage.size, eps)
    }

    @Test fun rightBindingMirrorsWhereTheOuterNumberGoes() {
        val left = b5.copy(numbers = PageNumbering(side = PageNumberSide.OUTER))
        val right = left.copy(binding = ComicBinding.RIGHT, firstPageLeft = true)
        fun align(setup: ComicSetup) = ComicPageLayout.pageNumber(setup, ComicPageLayout.frames(setup, 2591f, 3624f, 350f, 0), 350f, 0, null)!!.align
        assertEquals(PageNumberAlign.RIGHT, align(left))
        assertEquals(PageNumberAlign.LEFT, align(right))
    }

    @Test fun numbersCountFromTheStartUnlessThePageHasItsOwn() {
        val setup = b5.copy(numbers = PageNumbering(startAt = 5))
        assertEquals("5", ComicPageLayout.numberText(setup, 0, null))
        assertEquals("7", ComicPageLayout.numberText(setup, 2, " "))
        assertEquals("iv", ComicPageLayout.numberText(setup, 2, " iv "))
        assertNull(ComicPageLayout.pageNumber(setup.copy(numbers = PageNumbering(show = false)),
            ComicPageLayout.frames(setup, 2591f, 3624f, 350f, 0), 350f, 0, null))
    }

    @Test fun guidesAreFractionsOfTheVisiblePageAndFollowTheCrop() {
        val setup = ComicSetup(100f, 200f, 5f, ComicMargins(10f, 20f, 15f, 5f))
        val page = InkPage(width = 110f, height = 210f, dpi = 25.4f)
        val document = InkDocument(title = "Comic", pages = listOf(page), comic = setup)
        val guides = ComicPageLayout.guides(document, page)!!
        assertEquals(5f / 110f, guides.trim.left, 1e-4f)
        assertEquals(0f, guides.bleed.left, 1e-4f)
        assertEquals(1f, guides.bleed.bottom, 1e-4f)
        val cropped = page.copy(crop = PageCrop(left = .5f, top = 0f, right = 1f, bottom = 1f))
        val croppedGuides = ComicPageLayout.guides(document.copy(pages = listOf(cropped)), cropped)!!
        assertEquals((5f - 55f) / 55f, croppedGuides.trim.left, 1e-4f)
        assertNull(ComicPageLayout.guides(document.copy(comic = setup.copy(showGuides = false)), page))
        assertNull(ComicPageLayout.guides(document.copy(comic = null), page))
        assertNull(ComicPageLayout.guides(document.copy(kind = DocumentKind.PIXEL), page))
        assertNull(ComicPageLayout.guides(document, InkPage()))
    }

    @Test fun startingAComicSizesEveryPageAndNewNotebookPagesFollow() {
        val notebook = InkDocument(title = "Book", pages = listOf(InkPage(title = "Page 1")))
        val comic = ComicPageLayout.started(notebook, b5, 350f)
        assertEquals(b5, comic.comic)
        assertEquals(2591f, comic.pages.single().width)
        assertEquals(3624f, comic.pages.single().height)
        assertEquals(350f, comic.pages.single().dpi)
        assertEquals("the original is untouched", 1600f, notebook.pages.single().width)
        val added = ComicPageLayout.newPage(comic, InkPage(title = "Page 2"))
        assertEquals(2591f to 3624f, added.width to added.height)
        val plain = InkPage(title = "Plain")
        assertEquals(plain, ComicPageLayout.newPage(notebook, plain))
        assertEquals(plain, ComicPageLayout.newPage(comic.copy(kind = DocumentKind.CANVAS), plain))
        assertThrows(IllegalArgumentException::class.java) { ComicPageLayout.started(notebook.copy(kind = DocumentKind.PIXEL), b5, 350f) }
        assertThrows(IllegalArgumentException::class.java) { ComicPageLayout.started(notebook, b5.copy(trimWidth = 5f), 350f) }
        assertThrows(IllegalArgumentException::class.java) { ComicPageLayout.started(notebook, b5.copy(trimHeight = 400f), 600f) }
    }

    @Test fun setupProblemsNameTheField() {
        assertEquals(ComicSetupProblem.TRIM, b5.copy(trimWidth = 10f).problem())
        assertEquals(ComicSetupProblem.BLEED, b5.copy(bleed = 30f).problem())
        assertEquals(ComicSetupProblem.MARGINS, b5.copy(safe = ComicMargins(1f, 1f, -1f, 1f)).problem())
        assertEquals(ComicSetupProblem.MARGINS, b5.copy(safe = ComicMargins(1f, 1f, 100f, 90f)).problem())
        assertEquals(ComicSetupProblem.START, b5.copy(numbers = PageNumbering(startAt = 10000)).problem())
        assertEquals(ComicSetupProblem.FONT, b5.copy(numbers = PageNumbering(fontSize = 1f)).problem())
    }

    @Test fun filesWithoutASetupStillOpenAndSetupsRoundTrip() {
        val plain = InkDocument(title = "Old", pages = listOf(InkPage(title = "Page 1")))
        val encoded = DocumentCheckpointCodec.encode(plain)
        assertFalse("a plain file writes nothing new", encoded.contains("\"comic\""))
        assertNull(DocumentCheckpointCodec.decode(encoded).comic)
        val comic = plain.copy(comic = b5.copy(binding = ComicBinding.RIGHT, firstPageLeft = true,
            numbers = PageNumbering(edge = PageNumberEdge.TOP, side = PageNumberSide.CENTER, place = PageNumberPlace.OUTSIDE, startAt = 3)))
        val decoded = DocumentCheckpointCodec.decode(DocumentCheckpointCodec.encode(comic))
        assertNotNull(decoded.comic)
        assertEquals(comic.comic, decoded.comic)
    }
}
