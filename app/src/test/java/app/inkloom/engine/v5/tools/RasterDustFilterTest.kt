package app.inkloom.engine.v5.tools

import app.inkloom.engine.v5.surface.MaskTileSurface
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.settings.RasterFilterPreset
import app.inkloom.settings.RasterFilterPresetsCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class RasterDustFilterTest {
    private val black = 0xFF000000.toInt()
    private val white = 0xFFFFFFFF.toInt()

    private fun surface(width: Int = 128, height: Int = 64, tile: Int = 64, draw: app.inkloom.engine.v5.surface.PixelTileWriteTransaction.() -> Unit): PixelTileSurface =
        PixelTileSurface(width, height, tileSize = tile).apply { beginWrite("test").run { draw(); commit().close() } }

    private fun app.inkloom.engine.v5.surface.PixelTileWriteTransaction.rect(left: Int, top: Int, right: Int, bottom: Int, color: Int) {
        for (y in top until bottom) for (x in left until right) setPixel(x, y, color)
    }

    @Test fun removesSpecksUpToTheSizeAndKeepsLargerInk() {
        val source = surface {
            rect(10, 10, 13, 13, black) // 3 x 3 speck
            rect(30, 10, 36, 16, black) // 6 x 6 blob
            rect(40, 40, 100, 42, black) // long line
        }
        val result = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.RemoveDust(4))
        assertEquals(0, result.pixelAt(11, 11))
        assertEquals(black, result.pixelAt(32, 12))
        assertEquals(black, result.pixelAt(70, 41))
        assertEquals(black, source.pixelAt(11, 11))
    }

    @Test fun aSpeckAcrossATileEdgeIsJudgedAsAWhole() {
        // 3 px wide on each side of the tile boundary at x = 64.
        val source = surface { rect(61, 20, 67, 23, black); rect(58, 40, 70, 43, black) }
        val result = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.RemoveDust(6))
        assertEquals(0, result.pixelAt(62, 21))
        assertEquals(0, result.pixelAt(66, 21))
        // 12 px wide: larger than dust on both sides of the boundary.
        assertEquals(black, result.pixelAt(60, 41))
        assertEquals(black, result.pixelAt(68, 41))
    }

    @Test fun holesFillWithTheSurroundingInkOnlyInHoleMode() {
        val ink = 0xFF203040.toInt()
        val source = surface { rect(10, 10, 30, 30, ink); rect(18, 18, 20, 20, 0) }
        val specks = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.RemoveDust(4))
        assertEquals(0, specks.pixelAt(18, 18))
        val holes = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.RemoveDust(4, DustMode.SURROUNDING))
        assertEquals(ink, holes.pixelAt(18, 18))
        // The open space around the square is not a hole.
        assertEquals(0, holes.pixelAt(5, 5))
    }

    @Test fun specksOnWhitePaperTurnWhite() {
        val source = surface { rect(0, 0, 128, 64, white); rect(20, 20, 22, 22, black) }
        val result = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.RemoveDust(3, DustMode.WHITE_BACKGROUND))
        assertEquals(white, result.pixelAt(21, 21))
        assertEquals(white, result.pixelAt(60, 60))
    }

    @Test fun selectionLimitsTheCleanup() {
        val source = surface { rect(10, 10, 12, 12, black); rect(100, 10, 102, 12, black) }
        val mask = MaskTileSurface(128, 64, tileSize = 64)
        mask.beginWrite("left").run { for (y in 0 until 64) for (x in 0 until 64) setAlpha(x, y, 255); commit().close() }
        val result = RasterImageFilter.apply(source.snapshot(), RasterImageFilter.Effect.RemoveDust(4), mask.snapshot())
        assertEquals(0, result.pixelAt(10, 10))
        assertEquals(black, result.pixelAt(100, 10))
    }

    @Test fun presetKindIsAppendedAndModesMapToEffects() {
        assertEquals(RasterFilterPreset.QUICK_FILTER_KIND, RasterFilterPreset.EXTRACT_LINES_KIND + 1)
        assertEquals(RasterFilterPreset.LAST_PIXEL_KIND + 1, RasterFilterPreset.REMOVE_DUST_KIND)
        val kind = RasterFilterPreset.REMOVE_DUST_KIND
        assertEquals(DustMode.TRANSPARENCY, (RasterFilterPreset(kind = kind).effect() as RasterImageFilter.Effect.RemoveDust).mode)
        assertEquals(DustMode.WHITE_BACKGROUND, (RasterFilterPreset(kind = kind, mode = 1, dustSize = 9f).effect() as RasterImageFilter.Effect.RemoveDust).mode)
        val foreground = RasterFilterPreset(kind = kind, mode = 3, dustSize = 999f).effect() as RasterImageFilter.Effect.RemoveDust
        assertEquals(DustMode.FOREGROUND, foreground.mode)
        assertEquals(RasterDustFilter.MAX_SIZE, foreground.size)
        // A preset saved before the dust size existed decodes with the default.
        val old = RasterFilterPresetsCodec.decode("""[{"id":"a","name":"Old","kind":3,"strength":2.0}]""").single()
        assertEquals(4f, old.dustSize)
        assertThrows(IllegalArgumentException::class.java) { RasterImageFilter.Effect.RemoveDust(0) }
    }
}
