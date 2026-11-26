package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WebtoonSlicesTest {
    @Test fun slicesCarryTheRemainderOverPageJoins() {
        val slices = WebtoonSlices.plan(listOf(1000, 1000, 500), 800)
        assertEquals(listOf(800, 800, 800, 100), slices.map { it.height })
        assertEquals(listOf(WebtoonSegment(0, 0, 0, 800)), slices[0].segments)
        assertEquals(listOf(WebtoonSegment(0, 800, 0, 200), WebtoonSegment(1, 0, 200, 600)), slices[1].segments)
        assertEquals(listOf(WebtoonSegment(1, 600, 0, 400), WebtoonSegment(2, 0, 400, 400)), slices[2].segments)
        assertEquals(listOf(WebtoonSegment(2, 400, 0, 100)), slices[3].segments)
    }

    @Test fun everyRowOfTheStripLandsInExactlyOneSlice() {
        val heights = listOf(1280, 1280, 977, 1)
        val slices = WebtoonSlices.plan(heights, 333)
        assertEquals(heights.sum(), slices.sumOf { it.height })
        slices.forEach { slice -> assertEquals(slice.height, slice.segments.sumOf { it.height }) }
        heights.forEachIndexed { page, height ->
            assertEquals(height, slices.flatMap { it.segments }.filter { it.pageIndex == page }.sumOf { it.height })
        }
        // Pages are needed in order, so the exporter renders each page once.
        val order = slices.flatMap { it.segments }.map { it.pageIndex }
        assertEquals(order.sorted(), order)
    }

    @Test fun aSliceExactlyAsTallAsThePagesGivesOneImagePerPage() {
        val slices = WebtoonSlices.plan(listOf(1280, 1280), 1280)
        assertEquals(2, slices.size)
        assertTrue(slices.all { it.segments.size == 1 && it.height == 1280 })
    }

    @Test fun pageHeightsFollowTheStripWidth() {
        assertEquals(1280, WebtoonSlices.pageHeight(800f, 1280f, 800))
        assertEquals(640, WebtoonSlices.pageHeight(800f, 1280f, 400))
    }

    @Test fun imagesAreNumberedInOrder() {
        assertEquals("Episode 1_001.png", WebtoonSlices.entryName("Episode 1", 0, 12))
        assertEquals("Episode_1000.png", WebtoonSlices.entryName("Episode", 999, 1000))
        assertEquals("a_b_002.png", WebtoonSlices.entryName("a/b", 1, 2))
    }

    @Test fun theWebtoonPresetIsATallBuiltInPage() {
        val preset = PageTemplateCatalog.webtoon
        assertTrue(PageTemplateCatalog.isBuiltIn(preset.id))
        assertTrue(preset.height > preset.width)
        assertEquals(PageTemplateCatalog.blank.id, PageTemplateCatalog.builtIns.first { it.background == preset.background }.id)
    }
}
