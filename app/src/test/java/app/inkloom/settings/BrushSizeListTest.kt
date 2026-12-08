package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSizeListTest {
    @Test fun addingKeepsTheListSortedWithoutDoubles() {
        val added = BrushSizeList.added(BrushSizeList.STANDARD, 13f)
        assertEquals(added.sorted(), added)
        assertTrue(13f in added)
        assertEquals(added, BrushSizeList.added(added, 13.02f))
        assertEquals(BrushSizeList.STANDARD, BrushSizeList.removed(added, 13f))
    }

    @Test fun pixelPagesShowWholeSizesOnly() {
        val shown = BrushSizeList.shown(BrushSizeList.STANDARD, pixel = true)
        assertTrue(shown.all { it >= 1f && it == kotlin.math.round(it) })
        assertEquals(shown.distinct(), shown)
    }

    @Test fun bracketKeysStepThroughTheWholePalette() {
        // ] goes past the context bar's 48 to the palette's 50, and on up to 5000.
        assertEquals(50f, BrushSizeList.step(BrushSizeList.STANDARD, 48f, up = true, pixel = false))
        assertEquals(450f, BrushSizeList.step(BrushSizeList.STANDARD, 400f, up = true, pixel = false))
        assertEquals(5000f, BrushSizeList.step(BrushSizeList.STANDARD, 4000f, up = true, pixel = false))
        assertEquals(null, BrushSizeList.step(BrushSizeList.STANDARD, 5000f, up = true, pixel = false))
        // A size added to the palette is reached.
        val added = BrushSizeList.added(BrushSizeList.STANDARD, 13f)
        assertEquals(13f, BrushSizeList.step(added, 12f, up = true, pixel = false))
        assertEquals(12f, BrushSizeList.step(added, 13f, up = false, pixel = false))
        // Pixel pages step whole pixels up to 32.
        assertEquals(30f, BrushSizeList.step(BrushSizeList.STANDARD, 25f, up = true, pixel = true))
    }

    @Test fun deletingATileOnAPixelPageTakesItAway() {
        BrushSizeList.shown(BrushSizeList.STANDARD, pixel = true).forEach { size ->
            assertTrue("$size", size !in BrushSizeList.shown(BrushSizeList.removed(BrushSizeList.STANDARD, size), pixel = true))
        }
    }
}
