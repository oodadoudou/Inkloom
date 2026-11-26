package app.inkloom

import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkLayer
import app.inkloom.document.InkPage
import app.inkloom.document.PageBackground
import app.inkloom.document.PageRasterExportOptions
import app.inkloom.document.defaultInkLayers
import app.inkloom.engine.v5.surface.PixelTileSurface
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PixelExportTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val assets = DocumentAssetService(context)

    @Test fun pixelArtExportsAsHardSquareBlocks() {
        // An 8 × 8 checkerboard of red and blue.
        val source = PixelTileSurface(8, 8)
        source.beginWrite("checker").run {
            for (y in 0 until 8) for (x in 0 until 8) setPixel(x, y, if ((x + y) % 2 == 0) Color.RED else Color.BLUE)
            commit().close()
        }
        val reference = assets.saveRasterTileSurface(source)
        val page = InkPage(width = 8f, height = 8f, dpi = 72f, pixelArt = true,
            background = PageBackground.Paper(colorArgb = 0xFFFFFFFF),
            layers = defaultInkLayers() + InkLayer(id = "checker", name = "Checker", rasterTileSurface = reference))
        val file = File(context.cacheDir, "pixel-export.png")
        try {
            assets.exportPagePng(page, Uri.fromFile(file), PageRasterExportOptions(width = 32, height = 32, includeBackground = false))
            val bitmap = requireNotNull(BitmapFactory.decodeFile(file.path))
            assertEquals(32, bitmap.width)
            for (y in 0 until 32) for (x in 0 until 32) {
                val expected = if ((x / 4 + y / 4) % 2 == 0) Color.RED else Color.BLUE
                assertEquals("pixel ($x, $y)", expected, bitmap.getPixel(x, y))
            }
            bitmap.recycle()
        } finally {
            file.delete()
            assets.releaseRasterTileReservation(reference)
        }
    }
}
