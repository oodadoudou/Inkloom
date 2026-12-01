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
internal class LightTableImage(val entry: LightTableLayer, val bitmap: Bitmap, val filePixels: Float)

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

    /** Draws [images] onto a page [width] × [height] on screen whose model is [pageWidth] pixels wide. */
    fun draw(canvas: Canvas, images: List<LightTableImage>, width: Int, height: Int, pageWidth: Float) {
        images.forEach { image ->
            val entry = image.entry
            val bitmap = image.bitmap
            if (bitmap.isRecycled) return@forEach
            // A layer covers the page; a file shows at one image pixel per page pixel.
            val base = if (image.filePixels <= 0f) width / bitmap.width.toFloat() else image.filePixels * width / pageWidth.coerceAtLeast(1f)
            matrix.reset()
            matrix.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
            matrix.postScale(base * entry.scale * (if (entry.flipHorizontal) -1f else 1f), base * entry.scale * (if (entry.flipVertical) -1f else 1f))
            matrix.postRotate(entry.rotation)
            matrix.postTranslate(width / 2f + entry.x * width, height / 2f + entry.y * height)
            paint.alpha = (entry.opacity.coerceIn(0f, 1f) * 255f).toInt()
            paint.colorFilter = entry.colorMode.tint(entry.colorArgb)?.toColorFilter()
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
        rendered[source]?.let { (bitmap, filePixels) -> LightTableImage(item.layer, bitmap, filePixels) }
    }
}
