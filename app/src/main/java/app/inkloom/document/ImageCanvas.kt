package app.inkloom.document

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.TileResidency
import java.io.Closeable
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** How an image sits on a canvas made from it. */
enum class ImagePlacement {
    /** The canvas is the image's own pixel size. */
    IMAGE_SIZE,
    /** The canvas is the size chosen in New; the image fits inside it, whole and centred. */
    FIT,
}

/** Why a canvas cannot be made from an image, in both languages. */
class ImageCanvasRefusal(val english: String, val chinese: String) : IllegalArgumentException(english)

/** Where the upright image lands on the canvas, in canvas pixels. */
data class ImageFrame(val left: Int, val top: Int, val width: Int, val height: Int) {
    val right: Int get() = left + width
    val bottom: Int get() = top + height
}

object ImageCanvasLayout {
    /** The canvas made from an upright [imageWidth] × [imageHeight] image. */
    fun canvasSize(imageWidth: Int, imageHeight: Int, placement: ImagePlacement, chosenWidth: Int, chosenHeight: Int): Pair<Int, Int> {
        val (width, height) = if (placement == ImagePlacement.IMAGE_SIZE) imageWidth to imageHeight else chosenWidth to chosenHeight
        val sides = DocumentKinds.canvasSides
        if (width !in sides || height !in sides) throw ImageCanvasRefusal(
            "The image is $imageWidth × $imageHeight px; a canvas side must be ${sides.first}–${sides.last} px. Fit it into a chosen size instead.",
            "图片为 $imageWidth × $imageHeight 像素，画布每边须在 ${sides.first}–${sides.last} 像素之间。可以改为“适应所选尺寸”。",
        )
        return width to height
    }

    /** The image as large as it fits on the canvas, keeping its proportions, in the middle. */
    fun frame(imageWidth: Int, imageHeight: Int, canvasWidth: Int, canvasHeight: Int): ImageFrame {
        if (imageWidth == canvasWidth && imageHeight == canvasHeight) return ImageFrame(0, 0, canvasWidth, canvasHeight)
        val scale = minOf(canvasWidth.toDouble() / imageWidth, canvasHeight.toDouble() / imageHeight)
        val width = (imageWidth * scale).roundToInt().coerceIn(1, canvasWidth)
        val height = (imageHeight * scale).roundToInt().coerceIn(1, canvasHeight)
        return ImageFrame((canvasWidth - width) / 2, (canvasHeight - height) / 2, width, height)
    }

    /** EXIF orientations 5–8 turn the image a quarter, so its sides swap. */
    fun swapsSides(orientation: Int): Boolean = orientation in 5..8

    /**
     * Maps the stored image's pixels onto the upright image (EXIF orientation 1–8), as a matrix
     * over pixel edges: quarter turns and mirrors land every pixel exactly on another.
     */
    fun orientation(orientation: Int, width: Int, height: Int): Matrix = Matrix().apply {
        val w = width.toFloat(); val h = height.toFloat()
        when (orientation) {
            2 -> setValues(floatArrayOf(-1f, 0f, w, 0f, 1f, 0f, 0f, 0f, 1f))
            3 -> setValues(floatArrayOf(-1f, 0f, w, 0f, -1f, h, 0f, 0f, 1f))
            4 -> setValues(floatArrayOf(1f, 0f, 0f, 0f, -1f, h, 0f, 0f, 1f))
            5 -> setValues(floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f, 0f, 0f, 1f))
            6 -> setValues(floatArrayOf(0f, -1f, h, 1f, 0f, 0f, 0f, 0f, 1f))
            7 -> setValues(floatArrayOf(0f, -1f, h, -1f, 0f, w, 0f, 0f, 1f))
            8 -> setValues(floatArrayOf(0f, 1f, 0f, -1f, 0f, w, 0f, 0f, 1f))
            else -> reset()
        }
    }
}

/**
 * An image chosen to start a canvas from: its file, its stored size and its EXIF orientation.
 * A copy made from a picked or pasted image is deleted on [close].
 */
class ImageCanvasSource private constructor(
    val file: File,
    val storedWidth: Int,
    val storedHeight: Int,
    /** EXIF orientation, 1–8; 1 is upright. */
    val orientation: Int,
    private val ownsFile: Boolean,
) : Closeable {
    /** The upright image's width and height. */
    val width: Int get() = if (ImageCanvasLayout.swapsSides(orientation)) storedHeight else storedWidth
    val height: Int get() = if (ImageCanvasLayout.swapsSides(orientation)) storedWidth else storedHeight

    override fun close() { if (ownsFile) file.delete() }

    companion object {
        private const val COPY_LIMIT_BYTES = 512L * 1024 * 1024

        /** Copies [uri] (a picked or pasted image) where it can be read a band at a time. */
        fun copy(context: Context, uri: Uri, checkCancelled: () -> Unit = {}): ImageCanvasSource {
            val file = File.createTempFile("canvas-image-", ".img", context.cacheDir)
            try {
                val input = context.contentResolver.openInputStream(uri) ?: throw unreadable()
                input.use { source -> file.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024); var count = 0L
                    while (true) {
                        checkCancelled()
                        val read = source.read(buffer); if (read < 0) break
                        count += read
                        if (count > COPY_LIMIT_BYTES) throw ImageCanvasRefusal("The image file is over 512 MB.", "图片文件超过 512 MB。")
                        output.write(buffer, 0, read)
                    }
                } }
                return read(file, ownsFile = true)
            } catch (error: Throwable) {
                file.delete(); throw error
            }
        }

        /** [file] as an image source; a file not owned is left where it is. */
        fun read(file: File, ownsFile: Boolean = false): ImageCanvasSource {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw unreadable()
            val orientation = runCatching {
                ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL).takeIf { it in 1..8 } ?: ExifInterface.ORIENTATION_NORMAL
            return ImageCanvasSource(file, bounds.outWidth, bounds.outHeight, orientation, ownsFile)
        }

        internal fun unreadable() = ImageCanvasRefusal("This image could not be read.", "无法读取这张图片。")
    }
}

/**
 * Writes an image into a new layer's tiles a band at a time, saving as it goes so written tiles
 * can leave memory: a 50 MP photo never becomes one page-sized bitmap.
 */
internal class ImageCanvasWriter(
    private val save: (PixelTileSurface, RasterTileSurfaceRef?) -> RasterTileSurfaceRef,
    private val release: (RasterTileSurfaceRef?) -> Unit,
    /** How parts of the stored image are read; see [ImageRegions.decoded]. */
    private val openRegions: (ImageCanvasSource, sample: Int) -> ImageRegions = ImageRegions::decoded,
) {
    constructor(assets: DocumentAssetService, openRegions: (ImageCanvasSource, Int) -> ImageRegions = ImageRegions::decoded) :
        this(assets::saveRasterTileSurface, assets::releaseRasterTileReservation, openRegions)

    /** The new layer, [canvasWidth] × [canvasHeight], reserved until the caller releases it. [onProgress] hears bands done of all. */
    fun write(
        source: ImageCanvasSource, canvasWidth: Int, canvasHeight: Int,
        checkCancelled: () -> Unit = {}, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): RasterTileSurfaceRef {
        val frame = ImageCanvasLayout.frame(source.width, source.height, canvasWidth, canvasHeight)
        val surface = PixelTileSurface(canvasWidth, canvasHeight)
        val tile = surface.tileSize
        val bandHeight = tile * BAND_TILE_ROWS
        val band = Bitmap.createBitmap(canvasWidth, minOf(bandHeight, canvasHeight), Bitmap.Config.ARGB_8888)
        var reference: RasterTileSurfaceRef? = null
        try {
            BandReader(source, frame, openRegions).use { reader ->
                var unsaved = 0L
                val first = frame.top / tile * tile
                val total = (frame.bottom - first + bandHeight - 1) / bandHeight
                var top = first
                while (top < frame.bottom) {
                    onProgress((top - first) / bandHeight, total)
                    checkCancelled()
                    val rows = minOf(bandHeight, canvasHeight - top)
                    band.eraseColor(0)
                    reader.draw(Canvas(band), top, top + rows)
                    surface.beginWrite("image canvas").use { write ->
                        PixelTileBitmapAdapter.writeRows(write, band, top, rows, tile)
                        write.commit().close()
                    }
                    unsaved += canvasWidth.toLong() * rows * Int.SIZE_BYTES
                    if (unsaved >= SAVE_EVERY_BYTES) {
                        reference = saved(surface, reference)
                        unsaved = 0L
                        // Saved tiles have their copy on disk and may now leave memory.
                        TileResidency.trim(RESIDENT_BYTES)
                    }
                    top += rows
                }
            }
            checkCancelled()
            return saved(surface, reference)
        } catch (error: Throwable) {
            release(reference)
            throw error
        } finally {
            band.recycle()
        }
    }

    private fun saved(surface: PixelTileSurface, previous: RasterTileSurfaceRef?): RasterTileSurfaceRef =
        save(surface, previous).also { release(previous) }

    /** Reads the parts of the image each band needs, scaled and turned upright. */
    private class BandReader(private val source: ImageCanvasSource, private val frame: ImageFrame, openRegions: (ImageCanvasSource, Int) -> ImageRegions) : Closeable {
        /** Canvas pixels per stored pixel. */
        private val scale = frame.width.toFloat() / source.width
        private val scaled = frame.width != source.width || frame.height != source.height
        private val toCanvas = ImageCanvasLayout.orientation(source.orientation, source.storedWidth, source.storedHeight).apply {
            postScale(frame.width.toFloat() / source.width, frame.height.toFloat() / source.height)
            postTranslate(frame.left.toFloat(), frame.top.toFloat())
        }
        private val toImage = Matrix().also { require(toCanvas.invert(it)) }
        /** Skips whole powers of two of stored pixels when the image is shown much smaller. */
        private val sample = run { var sample = 1; while (scale * sample * 2 <= 1f) sample *= 2; sample }
        private val regions = openRegions(source, sample)
        private val paint = Paint().apply { isFilterBitmap = scaled }

        fun draw(canvas: Canvas, top: Int, bottom: Int) {
            val target = RectF(frame.left.toFloat(), maxOf(top, frame.top).toFloat(), frame.right.toFloat(), minOf(bottom, frame.bottom).toFloat())
            if (target.isEmpty) return
            val region = RectF().also { toImage.mapRect(it, target) }
            // A scaled image reads a little beyond the band so filtering at its edge sees the next pixels.
            val margin = if (scaled) ceil(2f / scale.coerceAtMost(1f)) else 0f
            val stored = Rect(
                floor(region.left - margin).toInt().coerceAtLeast(0), floor(region.top - margin).toInt().coerceAtLeast(0),
                ceil(region.right + margin).toInt().coerceAtMost(source.storedWidth), ceil(region.bottom + margin).toInt().coerceAtMost(source.storedHeight),
            )
            if (stored.isEmpty) return
            val part = regions.read(stored, sample)
            try {
                canvas.save()
                canvas.translate(0f, -top.toFloat())
                canvas.clipRect(target)
                canvas.drawBitmap(part, Matrix(toCanvas).apply {
                    preTranslate(stored.left.toFloat(), stored.top.toFloat())
                    preScale(stored.width().toFloat() / part.width, stored.height().toFloat() / part.height)
                }, paint)
                canvas.restore()
            } finally { part.recycle() }
        }

        override fun close() = regions.close()
    }

    companion object {
        /** Tile rows read and written at a time. */
        private const val BAND_TILE_ROWS = 2
        /** Written tiles are saved, and may leave memory, after about this much. */
        private const val SAVE_EVERY_BYTES = 32L * 1024 * 1024
        /** Tiles kept in memory while a large image is written. */
        private const val RESIDENT_BYTES = 48L * 1024 * 1024
    }
}

/** Parts of a stored image, each read at 1/sample of its size, in sRGB. */
internal fun interface ImageRegions : Closeable {
    /** [region] of the stored image (not turned upright), about 1/[sample] of its size; the caller recycles it. */
    fun read(region: Rect, sample: Int): Bitmap

    override fun close() {}

    companion object {
        /** The most pixels a format without part-by-part reading may decode at once (64 MB). */
        private const val WHOLE_READ_PIXELS = 16L * 1024 * 1024

        private fun options(sample: Int) = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }

        /**
         * Read part by part where Android can (JPEG, PNG, WebP, HEIF); other formats are read whole,
         * at 1/[sample] size, when that is small enough.
         */
        fun decoded(source: ImageCanvasSource, sample: Int): ImageRegions {
            val decoder = runCatching { @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(source.file.path, false) }.getOrNull()
            if (decoder != null) return object : ImageRegions {
                override fun read(region: Rect, sample: Int): Bitmap = decoder.decodeRegion(region, options(sample)) ?: throw ImageCanvasSource.unreadable()
                override fun close() = decoder.recycle()
            }
            return whole(source, sample)
        }

        /** The whole image decoded once, at 1/[sample] size, and parts copied out of it. */
        fun whole(source: ImageCanvasSource, sample: Int): ImageRegions {
            val pixels = ceil(source.storedWidth.toDouble() / sample) * ceil(source.storedHeight.toDouble() / sample)
            if (pixels > WHOLE_READ_PIXELS) throw ImageCanvasRefusal(
                "This image format can only be read whole, and the image is too large for that. Save it as PNG or JPEG first.",
                "这种格式的图片只能整张读取，而这张图片太大。请先另存为 PNG 或 JPEG。",
            )
            val whole = BitmapFactory.decodeFile(source.file.path, options(sample)) ?: throw ImageCanvasSource.unreadable()
            val across = whole.width.toFloat() / source.storedWidth
            val down = whole.height.toFloat() / source.storedHeight
            return object : ImageRegions {
                override fun read(region: Rect, sample: Int): Bitmap {
                    val left = floor(region.left * across).toInt().coerceIn(0, whole.width - 1)
                    val top = floor(region.top * down).toInt().coerceIn(0, whole.height - 1)
                    val right = ceil(region.right * across).toInt().coerceIn(left + 1, whole.width)
                    val bottom = ceil(region.bottom * down).toInt().coerceIn(top + 1, whole.height)
                    // A copy, never [whole] itself, which createBitmap may hand back for the full image.
                    return Bitmap.createBitmap(right - left, bottom - top, Bitmap.Config.ARGB_8888).also { part ->
                        Canvas(part).drawBitmap(whole, -left.toFloat(), -top.toFloat(), null)
                    }
                }
                override fun close() = whole.recycle()
            }
        }
    }
}
