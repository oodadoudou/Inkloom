package app.inkloom.document

import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ImageMaterialLayerTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    /** A 4 × 2 image: red left half, blue right half. */
    private val image = PatternImage(4, 2, IntArray(8) { if (it % 4 < 2) red else blue })
    private fun material(tiling: ImageTiling = ImageTiling.NONE, scale: Float = 1f, angle: Float = 0f, mirror: Boolean = false,
        offsetX: Float = 0f, centerX: Float = .5f, centerY: Float = .5f) =
        LayerGenerator.ImageMaterial("/image.png", 4, 2, centerX, centerY, scale, angle, tiling, mirror, offsetX)

    @Test fun repeatAndMirrorWrapIndices() {
        assertEquals(listOf(2, 3, 0, 1, 2, 3, 0), (-2..4).map { ImagePattern.wrap(it, 4, mirror = false) })
        assertEquals(listOf(3, 2, 1, 0, 0, 1, 2, 3, 3, 2), (-4..5).map { ImagePattern.wrap(it, 4, mirror = true) })
    }

    @Test fun mappingPlacesTheImageCentreOnThePageCentreAndScales() {
        val mapping = ImagePatternMapping(material(scale = 2f), 4, 2, 100, 100)
        assertEquals(2f, mapping.imageX(50f, 50f), 1e-4f)
        assertEquals(1f, mapping.imageY(50f, 50f), 1e-4f)
        // Two page pixels per image pixel.
        assertEquals(3f, mapping.imageX(52f, 50f), 1e-4f)
        val bounds = mapping.pageBounds()
        assertTrue(bounds.left <= 46 && bounds.right >= 54 && bounds.top <= 48 && bounds.bottom >= 52)
    }

    @Test fun rotationTurnsThePattern() {
        val mapping = ImagePatternMapping(material(angle = 90f), 4, 2, 100, 100)
        // A quarter turn clockwise: moving down the page walks along the image's x axis.
        assertEquals(3f, mapping.imageX(50f, 51f), 1e-3f)
        assertEquals(1f, mapping.imageY(50f, 51f), 1e-3f)
    }

    @Test fun decodedSizeStandsInForTheFileSize() {
        // The file is 400 px wide but decoded at 4: one decoded pixel spans 100 page pixels at scale 1.
        val big = LayerGenerator.ImageMaterial("/image.png", 400, 200)
        val mapping = ImagePatternMapping(big, 4, 2, 1000, 1000)
        assertEquals(3f, mapping.imageX(600f, 500f), 1e-3f)
    }

    @Test fun untiledSamplingIsTransparentOutsideAndTiledRepeats() {
        assertEquals(red, ImagePattern.sample(image, .5f, .5f, ImageTiling.NONE, false))
        assertEquals(blue, ImagePattern.sample(image, 3.5f, 1.5f, ImageTiling.NONE, false))
        assertEquals(0, ImagePattern.sample(image, 6.5f, .5f, ImageTiling.NONE, false))
        assertEquals(red, ImagePattern.sample(image, 4.5f, .5f, ImageTiling.HORIZONTAL, false))
        assertEquals(0, ImagePattern.sample(image, .5f, 3.5f, ImageTiling.HORIZONTAL, false))
        assertEquals(red, ImagePattern.sample(image, .5f, 3.5f, ImageTiling.BOTH, false))
        // Mirrored, the copy to the right starts with the blue edge.
        assertEquals(blue, ImagePattern.sample(image, 4.5f, .5f, ImageTiling.HORIZONTAL, true))
    }

    @Test fun anUntiledImageWritesOnlyTheTilesItCovers() {
        val surface = ImageMaterialRenderer.render(material(centerX = .1f, centerY = .1f), image, 512, 512, PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        val snapshot = surface.snapshot()
        assertEquals(setOf(PixelTileKey(0, 0)), snapshot.tileKeys)
        assertEquals(red, snapshot.pixelAt(50, 51))
        assertEquals(0, snapshot.pixelAt(300, 300))
    }

    @Test fun tilingFillsThePageAndOffsetSlidesThePattern() {
        val tiled = ImageMaterialRenderer.render(material(ImageTiling.BOTH), image, 300, 300, PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
        val columns = (300 + tiled.tileSize - 1) / tiled.tileSize
        assertEquals(columns * columns, tiled.tileCount)
        val leftOfCentre = tiled.pixelAt(149, 150)
        assertEquals(red, tiled.pixelAt(148, 10))
        assertEquals(blue, tiled.pixelAt(150, 280))
        // Half a copy of offset swaps red and blue.
        val shifted = ImageMaterialRenderer.render(material(ImageTiling.BOTH, offsetX = .5f), image, 300, 300, PixelTileFormat.PREMULTIPLIED_SRGB_8888).snapshot()
        assertEquals(red, leftOfCentre)
        assertEquals(blue, shifted.pixelAt(148, 10))
    }

    @Test fun highPrecisionPagesGetTheSameImage() {
        val surface = ImageMaterialRenderer.render(material(), image, 64, 64, PixelTileFormat.PREMULTIPLIED_LINEAR_EXTENDED_SRGB_F16)
        val pixel = surface.snapshot().linearPixelAt(31, 32)
        assertEquals(1f, pixel.alpha, 1e-3f)
        assertEquals(1f, pixel.red, 1e-2f)
        assertEquals(0f, pixel.blue, 1e-3f)
    }

    @Test fun placementIsHalfThePageAtMostAndNeverEnlarged() {
        assertEquals(.5f, LayerGenerator.ImageMaterial.placed("/a.png", 2000, 1000, 2000f).scale, 1e-4f)
        assertEquals(1f, LayerGenerator.ImageMaterial.placed("/a.png", 100, 100, 2000f).scale, 1e-4f)
    }

    @Test fun layersRoundTripAndOldLayersStillDecode() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val layer = InkLayer(name = "Pattern", generator = material(ImageTiling.BOTH, scale = .25f, mirror = true),
            textureOverlay = LayerTextureOverlay(.6f))
        val decoded = json.decodeFromString(InkLayer.serializer(), json.encodeToString(InkLayer.serializer(), layer))
        assertEquals(layer, decoded)
        assertEquals("/image.png", decoded.materialAssetPath)
        val old = json.decodeFromString(InkLayer.serializer(), """{"id":"a","name":"Old"}""")
        assertNull(old.textureOverlay)
        assertNull(old.materialAssetPath)
    }

    @Test fun backupsCanRelocateTheImageFile() {
        val moved = material().mapAsset { "assets/${it.substringAfterLast('/')}" }
        assertEquals("assets/image.png", moved.assetPath)
        assertEquals(LayerGenerator.Fill(), LayerGenerator.Fill().mapAsset { "x" })
        assertNull(LayerGenerator.Fill().assetPath)
    }
}
