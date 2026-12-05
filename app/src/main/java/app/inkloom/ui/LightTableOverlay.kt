package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import app.inkloom.document.AnimationLightTable
import app.inkloom.document.DocumentAssetService
import app.inkloom.document.InkPage
import app.inkloom.document.LightTableLayer
import app.inkloom.document.toColorFilter
import app.inkloom.engine.v5.surface.PixelRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One light table layer ready to draw: a layer rendered at the page's shape ([filePixels] 0), or a
 * registered file at its own pixels ([filePixels] of them per bitmap pixel, when it was read
 * smaller), centred on the page as CSP centres a registered file.
 */
internal class LightTableImage(val entry: LightTableLayer, val bitmap: Bitmap, val filePixels: Float,
                               val folderId: String = "", val anchorId: String = folderId) {
    fun with(entry: LightTableLayer) = LightTableImage(entry, bitmap, filePixels, folderId, anchorId)
}

/** Where a light table layer lies on the page on screen: its centre, half its size and its angle in degrees. */
internal data class LightTableFrame(val cx: Float, val cy: Float, val halfWidth: Float, val halfHeight: Float, val rotation: Float) {
    /** [x], [y] in the layer's own unrotated axes, from its centre. */
    fun local(x: Float, y: Float): Pair<Float, Float> {
        val a = Math.toRadians(-rotation.toDouble())
        val dx = x - cx; val dy = y - cy
        return (dx * kotlin.math.cos(a) - dy * kotlin.math.sin(a)).toFloat() to (dx * kotlin.math.sin(a) + dy * kotlin.math.cos(a)).toFloat()
    }

    /** A point given in the layer's own axes, on the page. */
    fun point(lx: Float, ly: Float): Pair<Float, Float> {
        val a = Math.toRadians(rotation.toDouble())
        return (cx + lx * kotlin.math.cos(a) - ly * kotlin.math.sin(a)).toFloat() to (cy + lx * kotlin.math.sin(a) + ly * kotlin.math.cos(a)).toFloat()
    }

    fun contains(x: Float, y: Float): Boolean = local(x, y).let { (lx, ly) -> kotlin.math.abs(lx) <= halfWidth && kotlin.math.abs(ly) <= halfHeight }
}

/**
 * CSP's light table on the canvas: under the drawings and over the paper, each light table layer
 * moved, turned, scaled and flipped as set, at its opacity and in its colour mode. Display only:
 * exports, fills and the eyedropper never see it.
 */
internal object LightTableOverlay {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()

    /** The layer [layerId] as it looks by itself, its pixels and its objects, [width] pixels wide. */
    fun renderLayer(page: InkPage, layerId: String, width: Int, assets: DocumentAssetService): Bitmap {
        val surface = assets.renderRasterLayerSurface(page, layerId, width).snapshot()
        val out = app.inkloom.engine.v5.android.PixelTileBitmapAdapter.render(surface, PixelRect(0, 0, surface.logicalWidth, surface.logicalHeight))
        if (page.elements.none { it.layerId == layerId }) return out
        // A light table layer is hidden on the page, so its objects are rendered as if shown.
        val shown = page.copy(layers = page.layers.map { if (it.id == layerId) it.copy(visible = true) else it })
        val objects = assets.renderElementLayerBitmap(shown, layerId, width)
        val merged = if (out.isMutable) out else out.copy(Bitmap.Config.ARGB_8888, true).also { out.recycle() }
        Canvas(merged).drawBitmap(objects, null, android.graphics.Rect(0, 0, merged.width, merged.height), Paint(Paint.FILTER_BITMAP_FLAG))
        objects.recycle()
        return merged
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    /** Where [image] lies on a page [width] × [height] on screen whose model is [pageWidth] pixels wide. */
    fun frame(image: LightTableImage, width: Int, height: Int, pageWidth: Float): LightTableFrame {
        val entry = image.entry
        // A layer covers the page; a file shows at one image pixel per page pixel.
        val base = if (image.filePixels <= 0f) width / image.bitmap.width.toFloat() else image.filePixels * width / pageWidth.coerceAtLeast(1f)
        return LightTableFrame(width / 2f + entry.x * width, height / 2f + entry.y * height,
            image.bitmap.width * base * entry.scale / 2f, image.bitmap.height * base * entry.scale / 2f, entry.rotation)
    }

    /** The Light table tool's frame round [frame]: corner squares scale it, the knob above turns it, inside moves it. */
    fun drawHandles(canvas: Canvas, frame: LightTableFrame, handle: Float) {
        val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (sx, sy) -> frame.point(sx * frame.halfWidth, sy * frame.halfHeight) }
        handlePaint.strokeWidth = handle / 6f
        for (pass in 0..1) {
            handlePaint.color = if (pass == 0) android.graphics.Color.WHITE else 0xFF2F62E0.toInt()
            handlePaint.strokeWidth = if (pass == 0) handle / 3f else handle / 6f
            corners.indices.forEach { i ->
                val (ax, ay) = corners[i]; val (bx, by) = corners[(i + 1) % 4]
                canvas.drawLine(ax, ay, bx, by, handlePaint)
            }
            val (tx, ty) = frame.point(0f, -frame.halfHeight)
            val (rx, ry) = frame.point(0f, -frame.halfHeight - handle * 3f)
            canvas.drawLine(tx, ty, rx, ry, handlePaint)
            canvas.drawCircle(rx, ry, handle * .8f, handlePaint)
            corners.forEach { (x, y) -> canvas.drawRect(x - handle / 2f, y - handle / 2f, x + handle / 2f, y + handle / 2f, handlePaint) }
        }
    }

    /** The centre the Light table tool's Move center set, as a small cross in a ring. */
    fun drawPivot(canvas: Canvas, entry: app.inkloom.document.LightTableLayer, width: Int, height: Int, handle: Float) {
        val px = entry.pivotX ?: return; val py = entry.pivotY ?: return
        val x = width / 2f + px * width; val y = height / 2f + py * height
        for (pass in 0..1) {
            handlePaint.color = if (pass == 0) android.graphics.Color.WHITE else 0xFF2F62E0.toInt()
            handlePaint.strokeWidth = if (pass == 0) handle / 3f else handle / 6f
            canvas.drawCircle(x, y, handle * .6f, handlePaint)
            canvas.drawLine(x - handle, y, x + handle, y, handlePaint)
            canvas.drawLine(x, y - handle, x, y + handle, handlePaint)
        }
    }

    /** Draws [images] onto a page [width] × [height] on screen whose model is [pageWidth] pixels wide. */
    fun draw(canvas: Canvas, images: List<LightTableImage>, width: Int, height: Int, pageWidth: Float) {
        images.forEach { image ->
            val entry = image.entry
            val bitmap = image.bitmap
            if (bitmap.isRecycled) return@forEach
            val frame = frame(image, width, height, pageWidth)
            matrix.reset()
            matrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
            matrix.postScale(frame.halfWidth * 2f / bitmap.width * (if (entry.flipHorizontal) -1f else 1f),
                frame.halfHeight * 2f / bitmap.height * (if (entry.flipVertical) -1f else 1f))
            matrix.postRotate(entry.rotation)
            matrix.postTranslate(frame.cx, frame.cy)
            paint.alpha = (entry.opacity.coerceIn(0f, 1f) * 255f).toInt()
            paint.colorFilter = entry.colorMode.tint(entry.colorArgb, entry.subColorArgb)?.toColorFilter()
            canvas.drawBitmap(bitmap, matrix, paint)
        }
    }
}

/** The light table layers the page shows, rendered off the main thread whenever they or their drawings change. */
@Composable
internal fun rememberLightTableImages(page: InkPage, assets: DocumentAssetService, width: Int): List<LightTableImage> {
    val context = LocalContext.current
    val shown = AnimationLightTable.shown(page.layers)
    // Moving or recolouring a layer redraws nothing; only new layers, files or drawings render again.
    val sources = shown.map { item -> Triple(item.layer.layerId, item.layer.fileUri, item.layer.layerId?.let { id -> page.layers.firstOrNull { it.id == id }?.rasterTileSurface }) }
    val rendered by produceState(emptyMap<Triple<String?, String?, Any?>, Pair<Bitmap, Float>>(), sources, width) {
        value = withContext(Dispatchers.IO) {
            sources.distinct().mapNotNull { source ->
                val (layerId, uri, _) = source
                runCatching {
                    if (layerId != null) source to (LightTableOverlay.renderLayer(page, layerId, width.coerceIn(1, 2048), assets) to 0f)
                    else {
                        val parsed = android.net.Uri.parse(requireNotNull(uri))
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
                        val bitmap = context.contentResolver.openInputStream(parsed)?.use {
                            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                        } ?: return@runCatching null
                        // A file read smaller still shows at its own size.
                        source to (bitmap to sample.toFloat())
                    }
                }.getOrNull()
            }.toMap()
        }
    }
    return shown.mapNotNull { item ->
        val source = Triple(item.layer.layerId, item.layer.fileUri, item.layer.layerId?.let { id -> page.layers.firstOrNull { it.id == id }?.rasterTileSurface })
        rendered[source]?.let { (bitmap, filePixels) -> LightTableImage(item.layer, bitmap, filePixels, item.folderId, item.anchorId) }
    }
}
