package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.net.Uri
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.TileResidency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A painting canvas made from an image: upright, placed as asked, alpha kept, read a band at a time.
 * Robolectric's region decoder returns blank parts, so these read parts out of the whole decoded
 * image ([ImageRegions.whole]) or from a formula; the device check covers the region decoder.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageCanvasTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val assets by lazy { DocumentAssetService(context) }

    /** Every pixel different, some see-through: a turned or mirrored copy cannot pass for another. */
    private fun straight(x: Int, y: Int): Int {
        val alpha = when ((x + 2 * y) % 5) { 0 -> 0; 1 -> 0x40; 2 -> 0x99; else -> 0xff }
        return (alpha shl 24) or ((x * 37 + 11 and 0xff) shl 16) or ((y * 53 + 7 and 0xff) shl 8) or (x * 5 + y * 3 and 0xff)
    }

    private fun png(width: Int, height: Int, orientation: Int? = null, pixel: (Int, Int) -> Int = ::straight): File {
        val file = File.createTempFile("source-", ".png", context.cacheDir)
        file.outputStream().use { output -> StreamingPng.write(output, width, height) { y, row -> for (x in row.indices) row[x] = pixel(x, y) } }
        if (orientation != null) ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, orientation.toString()); saveAttributes()
        }
        return file
    }

    private fun layer(source: ImageCanvasSource, width: Int, height: Int, checkCancelled: () -> Unit = {}, onProgress: (Int, Int) -> Unit = { _, _ -> }) =
        assets.loadRasterTileSurface(ImageCanvasWriter(assets, ImageRegions::whole).write(source, width, height, checkCancelled, onProgress)).snapshot()

    /** The stored pixels as the existing bitmap import keeps them. */
    private fun stored(file: File): PixelTileSurfaceSnapshot {
        val decoded = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        try { return PixelTileBitmapAdapter.import(decoded).snapshot() } finally { decoded.recycle() }
    }

    @Test fun everyExifOrientationTurnsTheImageUpright() {
        val width = 7; val height = 5
        for (orientation in 1..8) {
            val file = png(width, height, orientation)
            val source = ImageCanvasSource.read(file)
            assertEquals("orientation $orientation read from the file", orientation, source.orientation)
            val swaps = orientation >= 5
            assertEquals(if (swaps) height else width, source.width)
            assertEquals(if (swaps) width else height, source.height)
            // Where each upright pixel comes from, as EXIF defines the eight orientations.
            fun from(x: Int, y: Int): Pair<Int, Int> = when (orientation) {
                1 -> x to y
                2 -> width - 1 - x to y
                3 -> width - 1 - x to height - 1 - y
                4 -> x to height - 1 - y
                5 -> y to x
                6 -> y to height - 1 - x
                7 -> width - 1 - y to height - 1 - x
                else -> width - 1 - y to x
            }
            val expected = stored(file)
            val upright = layer(source, source.width, source.height)
            for (y in 0 until source.height) for (x in 0 until source.width) {
                val (sx, sy) = from(x, y)
                assertEquals("orientation $orientation at $x,$y", expected.pixelAt(sx, sy), upright.pixelAt(x, y))
            }
            file.delete()
        }
    }

    @Test fun anImageWithTransparencyKeepsItPixelForPixel() {
        val file = png(300, 170)
        val expected = stored(file)
        val layer = layer(ImageCanvasSource.read(file), 300, 170)
        var clear = 0; var partial = 0
        for (y in 0 until 170) for (x in 0 until 300) {
            val pixel = layer.pixelAt(x, y)
            assertEquals("pixel $x,$y", expected.pixelAt(x, y), pixel)
            when (pixel ushr 24) { 0 -> clear++; 0xff -> Unit; else -> partial++ }
        }
        assertTrue("see-through pixels stay see-through", clear > 0 && partial > 0)
    }

    @Test fun theCanvasIsTheImageSizeOrTheChosenSizeWithTheImageFittedInTheMiddle() {
        assertEquals(400 to 200, ImageCanvasLayout.canvasSize(400, 200, ImagePlacement.IMAGE_SIZE, 1000, 1000))
        assertEquals(1000 to 900, ImageCanvasLayout.canvasSize(400, 200, ImagePlacement.FIT, 1000, 900))
        assertEquals(ImageFrame(0, 75, 300, 150), ImageCanvasLayout.frame(400, 200, 300, 300))
        assertEquals(ImageFrame(75, 0, 150, 300), ImageCanvasLayout.frame(200, 400, 300, 300))
        assertEquals(ImageFrame(0, 0, 400, 200), ImageCanvasLayout.frame(400, 200, 400, 200))
        assertEquals("a small image grows to fit", ImageFrame(0, 50, 600, 300), ImageCanvasLayout.frame(40, 20, 600, 400))

        // Left half red, right half blue, opaque: fitted, it keeps its sides and leaves the rest clear.
        val file = png(400, 200) { x, _ -> if (x < 200) 0xffff0000.toInt() else 0xff0000ff.toInt() }
        val fitted = layer(ImageCanvasSource.read(file), 300, 300)
        val frame = ImageCanvasLayout.frame(400, 200, 300, 300)
        assertEquals("above the image", 0, fitted.pixelAt(150, frame.top - 2) ushr 24)
        assertEquals("below the image", 0, fitted.pixelAt(150, frame.bottom + 2) ushr 24)
        assertEquals(0xffff0000.toInt(), fitted.pixelAt(frame.left + 20, frame.top + 70))
        assertEquals(0xff0000ff.toInt(), fitted.pixelAt(frame.right - 20, frame.top + 70))
        assertEquals("inside, the image covers the canvas", 0xff, fitted.pixelAt(frame.left + 1, frame.bottom - 2) ushr 24)
    }

    @Test fun anImageLargerThanACanvasIsRefusedAtItsOwnSizeButMayFit() {
        try {
            ImageCanvasLayout.canvasSize(9000, 6000, ImagePlacement.IMAGE_SIZE, 0, 0)
            fail("A 9000 px side is past the canvas limit")
        } catch (refusal: ImageCanvasRefusal) {
            assertTrue(refusal.chinese, refusal.chinese.contains("9000 × 6000") && refusal.chinese.contains("8192"))
        }
        assertEquals(8000 to 6000, ImageCanvasLayout.canvasSize(9000, 6000, ImagePlacement.FIT, 8000, 6000))
    }

    @Test fun aHugeImageIsWrittenABandAtATimeWithItsPixelsAsStored() {
        val side = 8000
        // Opaque or clear only, so the pixels are exact however a decoder premultiplies.
        fun pixel(x: Int, y: Int) = straight(x % 251, y % 241).let { if (it ushr 24 < 0x80) 0 else it or (0xff shl 24) }
        val file = png(side, side, pixel = ::pixel)
        val largestPart = longArrayOf(0)
        val formula = { _: ImageCanvasSource, _: Int -> ImageRegions { region, _ ->
            largestPart[0] = maxOf(largestPart[0], region.width().toLong() * region.height())
            Bitmap.createBitmap(region.width(), region.height(), Bitmap.Config.ARGB_8888).apply {
                val row = IntArray(region.width())
                for (y in 0 until region.height()) {
                    for (x in row.indices) row[x] = pixel(region.left + x, region.top + y)
                    setPixels(row, 0, row.size, 0, y, row.size, 1)
                }
            }
        } }
        val start = TileResidency.residentByteCount
        var peak = 0L
        var bands = 0
        val reference = ImageCanvasWriter(assets, formula).write(ImageCanvasSource.read(file), side, side, {}) { done, _ ->
            bands = done
            peak = maxOf(peak, TileResidency.residentByteCount - start)
        }
        val page = side.toLong() * side * 4
        println("huge image: $bands bands, peak resident tiles ${peak / 1_048_576} MB of a ${page / 1_048_576} MB page")
        assertTrue("tiles in memory stay far below the page ($peak bytes)", peak < 96L * 1024 * 1024)
        assertTrue("each read is one band, never the page", largestPart[0] <= side.toLong() * 256)

        val layer = assets.loadRasterTileSurface(reference).snapshot()
        // Whole tiles across the page, each against the source pixels.
        for (key in listOf(PixelTileKey(0, 0), PixelTileKey(31, 17), PixelTileKey(62, 62), PixelTileKey(5, 61), PixelTileKey(48, 3))) {
            for (y in key.row * 128 until minOf(side, key.row * 128 + 128)) for (x in key.column * 128 until minOf(side, key.column * 128 + 128)) {
                assertEquals("pixel $x,$y", pixel(x, y), layer.pixelAt(x, y))
            }
        }
        assets.releaseRasterTileReservation(reference)
    }

    @Test fun cancellingLeavesNoFilesBehind() {
        val tiles = File(context.filesDir, "document-assets/pixel-tiles")
        fun stored() = tiles.walkTopDown().filter { it.isFile }.toSet()
        val before = stored()

        // An image picked and then let go: its copy is deleted.
        val original = png(600, 900)
        val picked = ImageCanvasSource.copy(context, Uri.fromFile(original))
        assertTrue(picked.file.exists())
        assertFalse(picked.file == original)
        picked.close()
        assertFalse("the picked image's copy is gone", picked.file.exists())
        assertTrue("the user's own file is untouched", original.exists())

        // Creating cancelled partway: what was written is collected.
        val source = ImageCanvasSource.copy(context, Uri.fromFile(original))
        var bands = 0
        try {
            ImageCanvasWriter(assets, ImageRegions::whole).write(source, 600, 900, checkCancelled = { if (++bands > 2) throw java.util.concurrent.CancellationException() })
            fail("cancelled")
        } catch (_: java.util.concurrent.CancellationException) {
        } finally { source.close() }
        assertFalse(source.file.exists())
        assets.garbageCollectUnreferencedAssets(emptyList())
        assertEquals("no tile files are left", before, stored())
        assertTrue("no image copies are left", context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("canvas-image-") })
    }

    @Test fun theImageBecomesTheBottomLayerAboveThePaper() {
        val document = DocumentKinds.picture("Photo", DocumentKind.CANVAS, 640, 480, PaperColorCatalog.WHITE)
        val reference = assets.saveRasterTileSurface(app.inkloom.engine.v5.surface.PixelTileSurface(640, 480))
        val layer = InkLayer(name = "背景图", rasterTileSurface = reference)
        val layers = DocumentKinds.withBottomLayer(document, layer).pages.single().layers
        assertEquals(LayerRole.BACKGROUND, layers[0].role)
        assertEquals(layer, layers[1])
        assertEquals("the first layer stays on top for painting", document.pages.single().layers.last(), layers.last())
        assertNotNull(layers[1].rasterTileSurface)
    }
}
