package app.inkloom

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.*
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Image material layers, texture overlay and LT conversion through the real asset service and export. */
class ImageMaterialLayerRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val assets = DocumentAssetService(context)

    /** An 8 × 8 picture: red left half, blue right half. */
    private fun picture(): File {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        for (y in 0 until 8) for (x in 0 until 8) bitmap.setPixel(x, y, if (x < 4) Color.RED else Color.BLUE)
        val file = File(context.cacheDir, "image-material-test.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        return file
    }

    private fun filled(width: Int, height: Int, color: (Int, Int) -> Int?): PixelTileSurface =
        PixelTileSurface(width, height).also { surface ->
            surface.beginWrite("fixture").run {
                for (row in 0 until (height + surface.tileSize - 1) / surface.tileSize)
                    for (column in 0 until (width + surface.tileSize - 1) / surface.tileSize) {
                        val left = column * surface.tileSize; val top = row * surface.tileSize
                        val w = minOf(surface.tileSize, width - left); val h = minOf(surface.tileSize, height - top)
                        editTile(PixelTileKey(column, row), PixelRect(0, 0, w, h)) { pixels, stride ->
                            for (y in 0 until h) for (x in 0 until w) color(left + x, top + y)?.let { pixels[y * stride + x] = it }
                        }
                    }
                commit().close()
            }
        }

    @Test fun aTiledImageMaterialRepeatsAcrossThePageAndReRendersOnEdit() {
        val page = InkPage(width = 64f, height = 64f, layers = defaultInkLayers())
        val material = LayerGenerator.ImageMaterial(picture().absolutePath, 8, 8, tiling = ImageTiling.BOTH)
        val prepared = GeneratedLayerEdits.create(assets, page, LayerIds.INK, material, "Pattern", null)
        try {
            val layer = prepared.edit.after.layers.single { it.name == "Pattern" }
            assertEquals(material, layer.generator)
            val pixels = assets.loadRasterTileSurface(requireNotNull(layer.rasterTileSurface)).snapshot()
            // The image is centred: x 28..31 red, 32..35 blue, then it repeats every 8 pixels.
            assertEquals(Color.RED, pixels.pixelAt(29, 3))
            assertEquals(Color.BLUE, pixels.pixelAt(33, 60))
            assertEquals(Color.RED, pixels.pixelAt(5, 40))
            val moved = GeneratedLayerEdits.update(assets, prepared.edit.after, layer.id, material.copy(offsetX = .5f))
            try {
                val shifted = assets.loadRasterTileSurface(requireNotNull(moved.edit.after.layers.single { it.id == layer.id }.rasterTileSurface)).snapshot()
                assertEquals(Color.BLUE, shifted.pixelAt(29, 3))
            } finally { moved.close() }
        } finally { prepared.close() }
    }

    @Test fun textureOverlayDarkensOnlyWhatIsBelowInTheExport() {
        val gray = Color.rgb(127, 127, 127)
        val base = assets.saveRasterTileSurface(filled(64, 64) { x, _ -> if (x < 32) gray else null })
        val grain = assets.saveRasterTileSurface(filled(64, 64) { _, _ -> Color.BLACK })
        val page = InkPage(width = 64f, height = 64f, background = PageBackground.Paper(0xFFFFFFFF), layers = listOf(
            InkLayer(id = "base", name = "Base", rasterTileSurface = base),
            InkLayer(id = "grain", name = "Grain", rasterTileSurface = grain, textureOverlay = LayerTextureOverlay(1f))))
        val exported = assets.renderPageBitmap(page, 64)
        try {
            assertTrue(Color.red(exported.getPixel(10, 10)) <= 2)
            // No layer below: the paper stays white, the black texture is not drawn.
            assertEquals(Color.WHITE, exported.getPixel(50, 10))
        } finally { exported.recycle() }
        val thumbnail = assets.renderLayerThumbnail(page, "grain", 64)
        try { assertEquals(Color.BLACK, thumbnail.getPixel(10, 10)) } finally { thumbnail.recycle() }
    }

    @Test fun ltConversionMakesLinesAndOneToneLayerPerShadingLevel() {
        val square = assets.saveRasterTileSurface(filled(64, 64) { x, y -> if (x in 16..47 && y in 16..47) Color.BLACK else Color.WHITE })
        val page = InkPage(width = 64f, height = 64f, layers = defaultInkLayers() + InkLayer(id = "photo", name = "Photo", rasterTileSurface = square))
        val prepared = LineToneConversionEdits.create(assets, page, "photo", LineToneSettings(toneLevels = 2))
        try {
            val after = prepared.edit.after
            val folder = after.layers.single { it.role == LayerRole.FOLDER }
            val children = after.layers.filter { it.parentId == folder.id }
            // Only the black square has shading: one tone layer, under the lines.
            assertEquals(listOf("Tone 1", "Lines"), children.map { it.name })
            assertFalse(after.layers.single { it.id == "photo" }.visible)
            val lines = assets.loadRasterTileSurface(requireNotNull(children.last().rasterTileSurface)).snapshot()
            assertEquals(Color.BLACK, lines.pixelAt(16, 30))
            assertEquals(0, lines.pixelAt(30, 30))
            assertEquals(0, lines.pixelAt(5, 5))
            val tone = children.first()
            assertTrue(tone.generator is LayerGenerator.Tone)
            assertNotNull(tone.mask?.surface)
        } finally { prepared.close() }
    }
}
