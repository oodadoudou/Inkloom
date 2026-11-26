package app.inkloom.ui

import app.inkloom.brushpresetv5.BuiltInBrushSource
import app.inkloom.brushpresetv5.ProceduralTipKind
import app.inkloom.engine.v5.material.BrushTipMaskRequest
import app.inkloom.engine.v5.material.GrainMaskRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceThumbnailCacheTest {
    private fun cache(max: Long = 100) = ByteBoundedLruCache<String, ByteArray>(max) { it.size.toLong() }

    @Test fun theLeastRecentlyUsedEntriesGoFirstWhenTheBudgetIsFull() {
        val cache = cache()
        cache.put("a", ByteArray(40)); cache.put("b", ByteArray(40))
        cache["a"]
        cache.put("c", ByteArray(40))
        assertNull("b was used least recently", cache["b"])
        assertEquals(listOf("a", "c"), cache.keys())
        assertEquals(80, cache.retainedBytes())
    }

    @Test fun aValueBiggerThanTheBudgetIsNeverKeptAndEvictsNothing() {
        val cache = cache()
        cache.put("a", ByteArray(60))
        assertFalse(cache.put("huge", ByteArray(101)))
        assertNull(cache["huge"])
        assertEquals(listOf("a"), cache.keys())
    }

    @Test fun replacingAKeyCountsOnlyTheNewValue() {
        val cache = cache()
        cache.put("a", ByteArray(70))
        cache.put("a", ByteArray(20))
        assertEquals(20, cache.retainedBytes())
        cache.put("b", ByteArray(80))
        assertEquals(listOf("a", "b"), cache.keys())
        assertEquals(100, cache.retainedBytes())
    }

    @Test fun manyEntriesStayWithinTheBudget() {
        val cache = cache(1_000)
        repeat(200) { cache.put("k$it", ByteArray(7 + it % 13)) }
        assertTrue(cache.retainedBytes() <= 1_000)
        assertNotNull("the newest entry is kept", cache["k199"])
    }

    @Test fun sizesAreRoundedUpToShareRenders() {
        assertEquals(64, SourceThumbnailKey.side(10f))
        assertEquals(192, SourceThumbnailKey.side(168f))
        assertEquals(192, SourceThumbnailKey.side(192f))
        assertEquals(256, SourceThumbnailKey.side(4000f))
        val source = BrushSourcePreview.BuiltIn(BuiltInBrushSource.CANVAS)
        assertEquals(SourceThumbnailKey.of(source, 150f), SourceThumbnailKey.of(source, 170f))
        assertNotEquals(SourceThumbnailKey.of(source, 90f), SourceThumbnailKey.of(source, 170f))
    }

    @Test fun keysFollowTheSettingsThatChangeThePicture() {
        val round = BrushSourcePreview.Procedural(ProceduralTipKind.ROUND, .5f, .8f, 3)
        assertEquals(SourceThumbnailKey.of(round, 128f), SourceThumbnailKey.of(round.copy(), 128f))
        assertNotEquals(SourceThumbnailKey.of(round, 128f), SourceThumbnailKey.of(round.copy(hardness = .6f), 128f))
        assertNotEquals(SourceThumbnailKey.of(round, 128f), SourceThumbnailKey.of(round.copy(kind = ProceduralTipKind.SQUARE), 128f))
        val grain = BrushSourcePreview.Grain(GrainMaskRequest("/a.png"))
        assertNotEquals(SourceThumbnailKey.of(grain, 128f) { 1 },
            SourceThumbnailKey.of(grain.copy(request = grain.request.copy(reversed = true)), 128f) { 1 })
    }

    @Test fun anImageEditedInPlaceGetsANewKeyAndGeneratedSourcesReadNoFile() {
        val shape = BrushSourcePreview.Shape(BrushTipMaskRequest("/tips/a.png", 1f))
        assertNotEquals(SourceThumbnailKey.of(shape, 64f) { 1L }, SourceThumbnailKey.of(shape, 64f) { 2L })
        val generated = SourceThumbnailKey.of(BrushSourcePreview.BuiltIn(BuiltInBrushSource.CHALK), 64f) { error("no file to read") }
        assertEquals(0L, generated.fileVersion)
        assertEquals("/tips/a.png", shape.path)
        assertEquals(-1L, SourceThumbnailKey.fileVersion("/missing/source.png"))
    }
}
