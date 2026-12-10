package app.inkloom.engine.v5.surface

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class ReusedPreviewBufferTest {
    private fun bigStroke(surface: PixelTileSurface) = surface.beginWrite("big stroke").apply {
        setPixel(10, 10, 0xff112233.toInt())
        setPixel(200, 10, 0xff445566.toInt())
    }

    @Test fun aBigStrokeReusesItsPreviewBuffersAndCopiesOnlyWhatChanged() {
        val surface = PixelTileSurface(256, 128, tileSize = 64).apply { reusedPreviewBytes = 1L }
        val stroke = bigStroke(surface)
        val first = stroke.previewSnapshot()
        val firstBuffer = stroke.workingTiles.getValue(PixelTileKey(0, 0)).previewBuffer

        stroke.setPixel(20, 30, 0xff778899.toInt())
        val second = stroke.previewSnapshot()

        assertEquals(0xff778899.toInt(), second.pixelAt(20, 30))
        assertEquals(0xff112233.toInt(), second.pixelAt(10, 10))
        assertEquals(0xff445566.toInt(), second.pixelAt(200, 10))
        assertSame(firstBuffer, stroke.workingTiles.getValue(PixelTileKey(0, 0)).previewBuffer)
        // The preview is a copy, not the working tile that commit hands to the layer.
        assertNotSame(stroke.workingTiles.getValue(PixelTileKey(0, 0)).pixels, firstBuffer)
        // A reused buffer is presentation only: the earlier frame now shows the later pixels too.
        assertEquals(0xff778899.toInt(), first.pixelAt(20, 30))
    }

    @Test fun aBigStrokeMayShowItsWorkingTilesWithoutACopy() {
        val surface = PixelTileSurface(256, 128, tileSize = 64).apply { reusedPreviewBytes = 1L }
        val stroke = bigStroke(surface)
        val preview = stroke.previewSnapshot(shareWhenLarge = true)
        val working = stroke.workingTiles.getValue(PixelTileKey(0, 0))
        assertEquals(null, working.previewBuffer)
        assertEquals(0xff112233.toInt(), preview.pixelAt(10, 10))
        // The preview reads the working tile itself: a later write shows in it without a new frame.
        stroke.setPixel(11, 10, 0xff445566.toInt())
        assertEquals(0xff445566.toInt(), preview.pixelAt(11, 10))
        stroke.commit()
        assertEquals(0xff112233.toInt(), surface.snapshot().pixelAt(10, 10))
    }

    @Test fun aSmallStrokeKeepsEachPreviewFrameUnchanged() {
        val surface = PixelTileSurface(256, 128, tileSize = 64).apply { reusedPreviewBytes = Long.MAX_VALUE }
        val stroke = bigStroke(surface)
        val first = stroke.previewSnapshot()
        stroke.setPixel(20, 30, 0xff778899.toInt())
        val second = stroke.previewSnapshot()

        assertEquals(0, first.pixelAt(20, 30))
        assertEquals(0xff778899.toInt(), second.pixelAt(20, 30))
    }

    @Test fun aBigStrokeCommitsTheSamePixelsItPreviewed() {
        val surface = PixelTileSurface(256, 128, tileSize = 64).apply { reusedPreviewBytes = 1L }
        val stroke = bigStroke(surface)
        stroke.previewSnapshot()
        stroke.setPixel(20, 30, 0xff778899.toInt())
        val preview = stroke.previewSnapshot()
        stroke.commit()
        val committed = surface.snapshot()

        listOf(10 to 10, 200 to 10, 20 to 30, 5 to 5).forEach { (x, y) ->
            assertEquals(preview.pixelAt(x, y), committed.pixelAt(x, y))
        }
    }

    @Test fun copiesOnlyTheRectangleAsked() {
        val source = Argb8888TileBuffer(IntArray(16) { it + 1 })
        val target = Argb8888TileBuffer(IntArray(16))
        source.copyRectInto(target, PixelRect(1, 1, 3, 2), 4)
        assertEquals(listOf(0, 0, 0, 0, 0, 6, 7, 0, 0, 0, 0, 0, 0, 0, 0, 0), target.values.toList())
    }
}
