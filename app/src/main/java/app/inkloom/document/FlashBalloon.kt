package app.inkloom.document

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.LruCache
import app.inkloom.engine.v5.android.PixelTileBitmapAdapter
import app.inkloom.engine.v5.surface.PixelTileFormat

/**
 * CSP's Flash sub tools as balloon objects: the flash lines ([PageElement.Balloon.flash]) laid out in
 * the balloon's own box (centre and inner ellipse as fractions of it), so the balloon moves and
 * scales with the Object tool like any balloon.
 */
object FlashBalloon {
    private const val MAX_SIDE = 4096
    private val cache by lazy { LruCache<String, Bitmap>(6) }

    /** The balloon a flash drawn as [lines] on a [pageWidth] × [pageHeight] page makes, on [layerId]. */
    fun of(lines: LayerGenerator.EffectLines, pageWidth: Float, pageHeight: Float, layerId: String): PageElement.Balloon {
        val cx = lines.centerX * pageWidth; val cy = lines.centerY * pageHeight
        val innerWidth = (lines.innerWidth * pageWidth).coerceAtLeast(1f); val innerHeight = (lines.innerHeight * pageHeight).coerceAtLeast(1f)
        val reach = reach(lines)
        val width = innerWidth + 2f * reach; val height = innerHeight + 2f * reach
        val boxed = lines.copy(centerX = .5f, centerY = .5f, innerWidth = innerWidth / width, innerHeight = innerHeight / height,
            onEditingLayer = false, shape = lines.shape?.copy(points = null, bends = emptyMap(), placedBends = emptyList()))
        return PageElement.Balloon(x = (cx - width / 2f) / pageWidth, y = (cy - height / 2f) / pageHeight, width = width, height = height,
            layerId = layerId, shape = BalloonShape.ELLIPSE, fillArgb = 0, lineWidth = 0f, flash = boxed)
    }

    /** How far the lines can reach out from the inner ellipse, in page units. */
    private fun reach(lines: LayerGenerator.EffectLines): Float {
        val shape = lines.shape ?: return lines.thickness * 4f + 200f
        return shape.length + shape.startGap + shape.jagHeight + lines.thickness * 2f
    }

    /** Draws [balloon]'s flash into the box at ([left], [top]), [width] × [height] canvas pixels. */
    fun draw(canvas: Canvas, balloon: PageElement.Balloon, flash: LayerGenerator.EffectLines, left: Float, top: Float, width: Float, height: Float) {
        val bitmap = runCatching { bitmap(balloon, flash) }.getOrNull() ?: return
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = (255 * balloon.opacity.coerceIn(0f, 1f)).toInt() }
        canvas.drawBitmap(bitmap, null, RectF(left, top, left + width, top + height), paint)
    }

    private fun bitmap(balloon: PageElement.Balloon, flash: LayerGenerator.EffectLines): Bitmap? {
        if (balloon.width < 1f || balloon.height < 1f) return null
        val fit = minOf(1f, MAX_SIDE / maxOf(balloon.width, balloon.height))
        val w = (balloon.width * fit).toInt().coerceAtLeast(1); val h = (balloon.height * fit).toInt().coerceAtLeast(1)
        val key = "${flash.hashCode()}:$w:$h"
        cache.get(key)?.let { return it }
        // Lines, gaps and lengths are page units; a box drawn smaller than the page scales them with it.
        val scaled = if (fit == 1f) flash else flash.copy(thickness = flash.thickness * fit, shape = flash.shape?.let {
            it.copy(length = it.length * fit, startGap = it.startGap * fit, gapDistance = it.gapDistance * fit, jagHeight = it.jagHeight * fit)
        })
        val surface = GeneratedLayerRenderer.render(scaled, w, h, 72f, PixelTileFormat.PREMULTIPLIED_SRGB_8888)
        val bitmap = PixelTileBitmapAdapter.render(surface.snapshot())
        cache.put(key, bitmap)
        return bitmap
    }
}
