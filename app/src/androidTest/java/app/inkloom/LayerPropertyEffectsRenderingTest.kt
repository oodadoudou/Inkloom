package app.inkloom

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import app.inkloom.document.*
import app.inkloom.engine.v5.surface.*
import app.inkloom.ui.InkCanvasView
import org.junit.Assert.*
import org.junit.Test

class LayerPropertyEffectsRenderingTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val assets = DocumentAssetService(instrumentation.targetContext)

    private fun blackSquare(): PixelTileSurface = PixelTileSurface(64, 64, 64).also { surface ->
        surface.beginWrite("square").run {
            editTile(PixelTileKey(0, 0), PixelRect(0, 0, 64, 64)) { pixels, stride ->
                for (y in 20 until 44) for (x in 20 until 44) pixels[y * stride + x] = Color.BLACK
            }
            commit().close()
        }
    }

    @Test fun edgeMatchesLiveExportAndThumbnailWithoutEditingTheLayer() {
        val source = blackSquare()
        val reference = assets.saveRasterTileSurface(source)
        val layer = InkLayer(id = "ink", name = "Ink", rasterTileSurface = reference,
            borderEffect = LayerBorderEffect.Edge(4f, 0xFFFF0000))
        val page = InkPage(width = 64f, height = 64f, background = PageBackground.Paper(0xffffffff), layers = listOf(layer))
        val exported = assets.renderPageBitmap(page, 64)
        val thumbnail = assets.renderLayerThumbnail(page, layer.id, 64)
        try {
            assertEquals(Color.RED, exported.getPixel(17, 30))
            assertEquals(Color.BLACK, exported.getPixel(30, 30))
            assertEquals(Color.WHITE, exported.getPixel(10, 30))
            assertEquals(Color.RED, thumbnail.getPixel(17, 30))
            instrumentation.runOnMainSync {
                val view = InkCanvasView(instrumentation.targetContext).apply {
                    layout(0, 0, 64, 64)
                    pagePaperColor = Color.WHITE
                    pageModelWidth = 64f
                    setDocumentLayers(page.layers)
                    setRasterLayerSurfaces(mapOf(layer.id to source))
                    layerOrder = listOf(layer.id)
                }
                val live = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(live))
                    for ((x, y) in listOf(17 to 30, 30 to 30, 10 to 30)) assertEquals(exported.getPixel(x, y), live.getPixel(x, y))
                } finally { live.recycle() }
            }
            assertEquals(0, source.pixelAt(17, 30))
        } finally {
            exported.recycle(); thumbnail.recycle()
            assets.releaseRasterTileReservation(reference)
        }
    }

    @Test fun mergingBakesToneExpressionAndEdgeExactlyAsDisplayed() {
        val gray = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            for (y in 16 until 48) for (x in 16 until 48) setPixel(x, y, 0xff707070.toInt())
        }
        val references = mutableListOf<RasterTileSurfaceRef>()
        val raster = try { assets.importRasterTileSurface(gray).also { references += it } } finally { gray.recycle() }
        try {
            val lower = InkLayer(id = "lower", name = "Lower")
            val upper = InkLayer(id = "upper", name = "Upper", rasterTileSurface = raster,
                toneEffect = LayerToneEffect(30f, 45f, ToneDotShape.CIRCLE),
                borderEffect = LayerBorderEffect.Edge(3f, 0xFF2266CC),
                expressionColor = LayerExpressionColor(LayerExpressionMode.GRAY))
            val page = InkPage(width = 64f, height = 64f, dpi = 300f, background = PageBackground.Paper(0xffffffff),
                layers = defaultInkLayers() + lower + upper)
            val plan = requireNotNull(RasterLayerMerge.plan(page,
                RasterLayerMergeRequest(RasterLayerMergeOperation.MERGE_DOWN, upper.id)).plan)
            val ref = assets.saveRasterTileSurface(assets.renderLayerMergeSurface(plan)).also { references += it }
            val merged = RasterLayerMerge.edit(page, plan, ref).apply(page, false)
            assertTrue(merged.layers.last().propertyEffects.isEmpty)
            val before = assets.renderPageBitmap(page, 64)
            val after = assets.renderPageBitmap(merged, 64)
            try {
                var worst = 0
                for (y in 0 until 64) for (x in 0 until 64) for (shift in listOf(0, 8, 16, 24))
                    worst = maxOf(worst, kotlin.math.abs((before.getPixel(x, y) ushr shift and 255) - (after.getPixel(x, y) ushr shift and 255)))
                assertTrue("Composite changed by $worst channel levels", worst <= 3)
                assertNotEquals("the effects are visible", 0xff707070.toInt(), before.getPixel(32, 32))
            } finally { before.recycle(); after.recycle() }
        } finally { references.forEach(assets::releaseRasterTileReservation) }
    }

    @Test fun clippedFolderShowsOnlyOverTheLayerBelow() {
        val references = mutableListOf<RasterTileSurfaceRef>()
        fun raster(color: Int, left: Int, right: Int): RasterTileSurfaceRef {
            val bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            for (y in 0 until 64) for (x in left until right) bitmap.setPixel(x, y, color)
            return try { assets.importRasterTileSurface(bitmap).also { references += it } } finally { bitmap.recycle() }
        }
        val base = InkLayer(id = "base", name = "Base", rasterTileSurface = raster(Color.BLACK, 0, 32))
        val folder = InkLayer(id = "shading", name = "Shading", role = LayerRole.FOLDER, clippedToBelow = true)
        val child = InkLayer(id = "shade", name = "Shade", parentId = folder.id, rasterTileSurface = raster(Color.RED, 0, 64))
        val page = InkPage(width = 64f, height = 64f, background = PageBackground.Paper(0xffffffff),
            layers = defaultInkLayers() + base + folder + child)
        val exported = assets.renderPageBitmap(page, 64)
        try {
            assertEquals(Color.RED, exported.getPixel(10, 10))
            assertEquals(Color.WHITE, exported.getPixel(50, 10))
        } finally {
            exported.recycle()
            references.forEach(assets::releaseRasterTileReservation)
        }
    }
}
