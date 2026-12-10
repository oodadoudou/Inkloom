package app.inkloom.settings

import app.inkloom.model.SystemBrushCatalog
import org.junit.Assert.*
import org.junit.Test

class BrushPagesTest {
    private val names = BrushPageNames("Basic", "Paint mixing", "My brushes", "Binary")
    private val sample = BrushPages(listOf(BrushPage("A", listOf("a", "b", "c")), BrushPage("B", listOf("x"))))

    @Test fun firstPagesComeFromTheLibrary() {
        val system = SystemBrushCatalog.brushes
        val pages = BrushPages.initial(system, emptyList(), names)
        assertEquals("no imported brushes, no page for them", listOf("Basic", "Paint mixing", "Binary"), pages.pages.map { it.name })
        assertEquals(BrushPages.BINARY_IDS, pages.pages[2].brushIds)
        assertTrue("the everyday brushes exist", pages.pages[0].brushIds.size >= 6)
        assertTrue("every id is a real brush", pages.pages.flatMap { it.brushIds }.all { id -> system.any { it.id == id } })
        assertTrue("the paint mixing set", "system-fluid-brush" in pages.pages[1].brushIds)
        val imported = system.first().copy(id = "imported-1", name = "Mine")
        assertEquals(listOf("imported-1"), BrushPages.initial(system, listOf(imported), names).pages.last().brushIds)
    }

    @Test fun theBinaryPageReachesSavedPagesOnce() {
        val system = SystemBrushCatalog.brushes
        val saved = sample.select(1)
        val grown = saved.withNewPages(system, names)
        assertEquals("it comes after the user's own pages", listOf("A", "B", "Binary"), grown.pages.map { it.name })
        assertEquals("the page shown stays shown", "B", grown.currentPage?.name)
        assertSame("it is added only once", grown, grown.withNewPages(system, names))
        val deleted = BrushPages.decode(BrushPages.encode(grown.deletePage(2)))!!
        assertEquals("a deleted binary page stays deleted", listOf("A", "B"), deleted.withNewPages(system, names).pages.map { it.name })
        assertSame("new pages already have it", BrushPages.initial(system, emptyList(), names).let { it.withNewPages(system, names) === it }, true)
    }

    @Test fun pagesAreAddedRenamedMovedAndDeleted() {
        val added = sample.addPage("  C  ")
        assertEquals("C", added.pages.last().name); assertEquals(2, added.currentIndex)
        assertEquals("Z", added.renamePage(0, "Z").pages[0].name)
        assertSame("a blank name is refused", added, added.renamePage(0, " "))
        val moved = added.movePage(2, 0)
        assertEquals(listOf("C", "A", "B"), moved.pages.map { it.name })
        assertEquals("the page shown stays shown", "C", moved.currentPage?.name)
        val deleted = moved.deletePage(0)
        assertEquals(listOf("A", "B"), deleted.pages.map { it.name })
        assertEquals(1, BrushPages(listOf(BrushPage("A"))).deletePage(0).pages.size)
        val copy = sample.duplicatePage(0, "A copy")
        assertEquals(listOf("A", "A copy", "B"), copy.pages.map { it.name })
        assertEquals(listOf("a", "b", "c"), copy.pages[1].brushIds)
    }

    @Test fun tilesAreAddedMovedAndRemoved() {
        assertEquals(listOf("a", "b", "c", "d"), sample.addBrush(0, "d").pages[0].brushIds)
        assertEquals("a brush already there moves", listOf("c", "a", "b"), sample.addBrush(0, "c", at = 0).pages[0].brushIds)
        assertEquals(listOf("b", "c", "a"), sample.moveBrush(0, 0, 2).pages[0].brushIds)
        assertEquals(listOf("a", "c"), sample.removeBrush(0, "b").pages[0].brushIds)
        val across = sample.moveBrushToPage("a", 0, 1)
        assertEquals(listOf("b", "c"), across.pages[0].brushIds); assertEquals(listOf("x", "a"), across.pages[1].brushIds)
        assertEquals("an import lands at the end", listOf("x", "i1", "i2"), sample.addBrushes(1, listOf("i1", "i2")).pages[1].brushIds)
        assertEquals(listOf("a", "n", "c"), sample.replaceBrush("b", "n").pages[0].brushIds)
        assertTrue(sample.forget("x").pages[1].brushIds.isEmpty())
    }

    @Test fun savedPagesReadBackAndDamageFallsBack() {
        val saved = sample.select(1)
        assertEquals(saved, BrushPages.decode(BrushPages.encode(saved)))
        assertNull(BrushPages.decode(null)); assertNull(BrushPages.decode("{oops")); assertNull(BrushPages.decode("""{"pages":[]}"""))
        assertEquals("an index past the end shows the last page", 1, BrushPages(sample.pages, current = 9).currentIndex)
    }
}
