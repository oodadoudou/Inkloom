package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.*
import org.junit.Test

class LineToneConversionTest {
    @Test fun brightnessSplitsIntoEqualBandsAndPaperHasNoTone() {
        assertEquals(0, ToneLevels.band(0f, 2))
        assertEquals(0, ToneLevels.band(.3f, 2))
        assertEquals(1, ToneLevels.band(.5f, 2))
        assertNull(ToneLevels.band(.7f, 2))
        assertNull(ToneLevels.band(1f, 2))
        assertEquals(2, ToneLevels.band(.6f, 3))
        assertNull(ToneLevels.band(.1f, 0))
    }

    @Test fun darkerBandsGetDenserTones() {
        assertEquals(5f / 6f, ToneLevels.density(0, 2), 1e-5f)
        assertEquals(.5f, ToneLevels.density(1, 2), 1e-5f)
        val three = (0 until 3).map { ToneLevels.density(it, 3) }
        assertEquals(three.sortedDescending(), three)
        assertThrows(IllegalArgumentException::class.java) { ToneLevels.density(2, 2) }
    }

    @Test fun bandMasksDoNotOverlap() {
        val brightness = floatArrayOf(0f, .4f, .9f, .2f)
        val masks = ToneLevels.bandMasks(brightness, 2)
        assertEquals(listOf(-1, 0, 0, -1), masks[0].map { it.toInt() })
        assertEquals(listOf(0, -1, 0, 0), masks[1].map { it.toInt() })
    }

    @Test fun toneMasksCoverEachBandOfTheImage() {
        // Left third black, middle grey, right white, on two tiles.
        val image = PixelTileSurface(128, 64, tileSize = 64).also { surface ->
            surface.beginWrite("fixture").run {
                for (y in 0 until 64) for (x in 0 until 128) setPixel(x, y, when {
                    x < 40 -> 0xFF000000.toInt(); x < 80 -> 0xFF808080.toInt(); else -> -1
                })
                commit().close()
            }
        }.snapshot()
        val masks = ToneMasks.of(image, 2).toMap()
        assertEquals(setOf(0, 1), masks.keys)
        assertEquals(255, masks.getValue(0).alphaAt(10, 10))
        assertEquals(0, masks.getValue(0).alphaAt(60, 10))
        assertEquals(255, masks.getValue(1).alphaAt(60, 10))
        assertEquals(0, masks.getValue(1).alphaAt(100, 10))
        assertTrue(ToneMasks.of(image, 0).isEmpty())
    }

    @Test fun conversionAddsAFolderOfTonesUnderLinesAboveTheHiddenSource() {
        val ink = InkLayer(id = "photo", name = "Ink")
        val top = InkLayer(id = "top", name = "Top")
        val page = InkPage(layers = defaultInkLayers() + ink + top)
        val ref = { id: String -> RasterTileSurfaceRef("/$id.json", id, 64, 64, 64, 1) }
        val mask = LayerMask(surface = MaskTileSurfaceRef("/m.mask", "m", 64, 64, 64, 1, 0, 1))
        val tones = listOf(LineToneConversionEdits.ToneLayer(ref("t1"), mask, LayerGenerator.Tone(density = .8f)),
            LineToneConversionEdits.ToneLayer(ref("t2"), mask, LayerGenerator.Tone(density = .5f)))
        val after = LineToneConversionEdits.assemble(page, ink, visible = false, LineToneNames(), ref("lines"), tones)
        val ids = after.layers.map { it.name }
        val folder = after.layers.single { it.role == LayerRole.FOLDER }
        assertEquals(listOf("Ink", "LT conversion", "Tone 1", "Tone 2", "Lines", "Top"), ids.drop(ids.indexOf("Ink")))
        assertTrue(after.layers.filter { it.name.startsWith("Tone") || it.name == "Lines" }.all { it.parentId == folder.id })
        assertFalse(after.layers.single { it.id == "photo" }.visible)
        assertEquals(.8f, (after.layers.single { it.name == "Tone 1" }.generator as LayerGenerator.Tone).density)
        assertEquals(mask, after.layers.single { it.name == "Tone 2" }.mask)
        assertEquals(ref("lines"), after.layers.single { it.name == "Lines" }.rasterTileSurface)
        // The visible image goes on top and hides nothing.
        val visible = LineToneConversionEdits.assemble(page, ink, visible = true, LineToneNames(), ref("lines"), emptyList())
        assertEquals("Lines", visible.layers.last().name)
        assertTrue(visible.layers.single { it.id == "photo" }.visible)
        assertNull(visible.layers.single { it.role == LayerRole.FOLDER }.parentId)
    }
}
