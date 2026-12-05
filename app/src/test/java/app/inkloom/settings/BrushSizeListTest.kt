package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushSizeListTest {
    @Test fun addingKeepsTheListSortedWithoutDoubles() {
        val added = BrushSizeList.added(BrushSizeList.CSP, 13f)
        assertEquals(added.sorted(), added)
        assertTrue(13f in added)
        assertEquals(added, BrushSizeList.added(added, 13.02f))
        assertEquals(BrushSizeList.CSP, BrushSizeList.removed(added, 13f))
    }

    @Test fun pixelPagesShowWholeSizesOnly() {
        val shown = BrushSizeList.shown(BrushSizeList.CSP, pixel = true)
        assertTrue(shown.all { it >= 1f && it == kotlin.math.round(it) })
        assertEquals(shown.distinct(), shown)
    }
}
