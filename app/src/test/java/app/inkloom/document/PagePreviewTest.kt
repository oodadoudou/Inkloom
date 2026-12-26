package app.inkloom.document

import android.graphics.Bitmap
import app.inkloom.engine.v5.surface.PixelTileSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/** The small pictures beside the canvas look like the page rendered whole. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PagePreviewTest {
    private val assets by lazy { DocumentAssetService(RuntimeEnvironment.getApplication()) }
    private val width = 1500
    private val height = 1100

    /** Soft, slowly changing colours over part of the page, so any way of making it smaller agrees. */
    private fun layer(id: String, red: Int, left: Int, opacity: Float = 1f): InkLayer {
        val surface = PixelTileSurface(width, height).apply {
            beginWrite("paint").run {
                for (y in 100 until 1000) for (x in left until left + 800) setPixel(x, y, (0xff shl 24) or (red shl 16) or ((x * 255 / width) shl 8) or (y * 255 / height))
                commit().close()
            }
        }
        return InkLayer(id = id, name = id, opacity = opacity, rasterTileSurface = assets.saveRasterTileSurface(surface))
    }

    private fun page(vararg layers: InkLayer) = InkPage(width = width.toFloat(), height = height.toFloat(), layers = layers.toList())

    /** Alike everywhere but within two pixels of [columns] and [rows], where something painted ends, which each way of making it smaller shares out in its own way. */
    private fun assertAlike(expected: Bitmap, actual: Bitmap, columns: List<Float> = emptyList(), rows: List<Float> = emptyList()) {
        assertEquals(expected.width, actual.width); assertEquals(expected.height, actual.height)
        for (y in 0 until expected.height) for (x in 0 until expected.width) {
            // An edge may be hard in one and soft in the other.
            if (columns.any { abs(x + .5f - it) < 2.5f } || rows.any { abs(y + .5f - it) < 2.5f }) continue
            val a = expected.getPixel(x, y); val b = actual.getPixel(x, y)
            val far = listOf(24, 16, 8, 0).maxOf { abs((a ushr it and 255) - (b ushr it and 255)) }
            assertTrue("$far apart at $x, $y of ${expected.width}", far <= 3)
        }
    }

    /** The middle of what is painted, weighed by how solid it is. */
    private fun middle(bitmap: Bitmap): Pair<Double, Double> {
        var sum = 0.0; var across = 0.0; var down = 0.0
        for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) {
            val a = (bitmap.getPixel(x, y) ushr 24).toDouble()
            sum += a; across += a * x; down += a * y
        }
        return across / sum to down / sum
    }

    @Test fun aPreviewLooksLikeThePage() {
        val page = page(layer("low", 200, 100), layer("high", 40, 500, opacity = .5f))
        val columns = listOf(100, 500, 900, 1300); val rows = listOf(100, 1000)
        fun check(shown: InkPage, size: Int, left: Float, top: Float, across: Float, sides: List<Int> = columns, ends: List<Int> = rows) =
            assertAlike(assets.renderPageBitmap(shown, size), assets.renderPagePreview(shown, size),
                sides.map { (it - left) * size / across }, ends.map { (it - top) * size / across })
        for (size in listOf(90, 200, 360, 700)) check(page, size, 0f, 0f, 1500f)
        val cropped = page.copy(crop = PageCrop(.2f, .1f, .8f, .7f))
        check(cropped, 200, 300f, 110f, 900f)
        val turned = page.copy(layers = page.layers.map { it.copy(rasterRotationQuarterTurns = 2) })
        check(turned, 200, 0f, 0f, 1500f, columns.map { width - it }, rows.map { height - it })
    }

    @Test fun aLayerThumbnailLooksLikeTheLayer() {
        val page = page(layer("low", 200, 100), layer("high", 40, 500, opacity = .5f))
        val whole = assets.renderRasterLayerBitmap(page, "high", 96)
        val thumbnail = assets.renderLayerThumbnail(page, "high", 96)
        assertAlike(whole, thumbnail, listOf(500, 1300).map { it * 96f / width }, listOf(100, 1000).map { it * 96f / width })
        // Where the paint lies, to a small part of a thumbnail's pixel.
        val (x, y) = middle(thumbnail)
        assertEquals(900.0 * 96 / width - .5, x, .05)
        assertEquals(550.0 * thumbnail.height / height - .5, y, .05)
    }

    @Test fun aThumbnailCanShowOnlyWhatIsDrawn() {
        val surface = PixelTileSurface(4000, 3000).apply {
            beginWrite("paint").run { for (y in 1500 until 1800) for (x in 3000 until 3600) setPixel(x, y, 0xFF2040C0.toInt()); commit().close() }
        }
        val page = InkPage(width = 4000f, height = 3000f, layers = listOf(InkLayer(id = "a", name = "a", visible = false, opacity = .2f, rasterTileSurface = assets.saveRasterTileSurface(surface)),
            InkLayer(id = "empty", name = "empty")))
        val whole = assets.renderLayerThumbnail(page, "a", 96)
        val zoomed = assets.renderLayerThumbnail(page, "a", 96, toContent = true)
        fun covered(bitmap: Bitmap): Float { var n = 0; for (y in 0 until bitmap.height) for (x in 0 until bitmap.width) if (bitmap.getPixel(x, y) ushr 24 > 200) n++; return n / (bitmap.width * bitmap.height).toFloat() }
        assertTrue(covered(whole) < .03f)
        assertTrue("${covered(zoomed)} covered", covered(zoomed) > .75f)
        assertEquals(96, maxOf(zoomed.width, zoomed.height))
        // Twice as wide as tall, as it was drawn.
        assertEquals(2f, zoomed.width / zoomed.height.toFloat(), .15f)
        assertEquals(0xFF2040C0.toInt(), zoomed.getPixel(zoomed.width / 2, zoomed.height / 2))
        val large = assets.renderCelThumbnail(page, "a", 640, toContent = true)
        assertEquals(640, maxOf(large.width, large.height))
        // Nothing drawn: the whole canvas, empty.
        val empty = assets.renderLayerThumbnail(page, "empty", 96, toContent = true)
        assertEquals(96 to 72, empty.width to empty.height)
    }

    @Test fun aTinyMarkIsShownWithRoomAroundItsMiddle() {
        val picture = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888).apply { setPixel(100, 50, 0xFF000000.toInt()) }
        val crop = ContentCrop.around(picture, PageCrop())!!
        assertEquals(PageCropTransform.MIN_SIZE, crop.right - crop.left, .001f)
        assertEquals(.5025f, (crop.left + crop.right) / 2f, .001f)
        assertEquals(crop, PageCropTransform.normalized(crop))
        assertEquals(null, ContentCrop.around(Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888), PageCrop()))
    }
}
