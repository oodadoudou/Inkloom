package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import app.inkloom.brushpresetv5.BrushBlendMode
import app.inkloom.document.GradientDefinition
import app.inkloom.document.GradientShaderFactory
import app.inkloom.engine.v5.composite.StrokeBlend
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelRect
import app.inkloom.engine.v5.surface.PixelTileFormat
import app.inkloom.engine.v5.surface.PixelTileKey
import app.inkloom.engine.v5.surface.PixelTileSurface
import app.inkloom.engine.v5.surface.RasterSelectionContent
import app.inkloom.engine.v5.surface.RasterSelectionEdit

/**
 * Paints a gradient straight into a raster layer with a blending mode, one tile at a time. Used
 * when the gradient tool's mode is not Normal; Normal gradients stay editable elements. With
 * [paint]'s replace, as for the transparent drawing colour, the gradient replaces the pixels.
 */
internal object RasterGradientPaint {
    /** Coordinates are layer pixels. Returns null when nothing could be painted. */
    fun paint(
        surface: PixelTileSurface,
        definition: GradientDefinition,
        startX: Float, startY: Float, endX: Float, endY: Float,
        mode: BrushBlendMode,
        selection: MaskTileSurfaceSnapshot?,
        preserveAlpha: Boolean,
        replace: Boolean = false,
    ): RasterSelectionEdit? {
        if (surface.pixelFormat != PixelTileFormat.PREMULTIPLIED_SRGB_8888) return null
        val width = surface.logicalWidth
        val height = surface.logicalHeight
        val bounds = selection?.let { RasterSelectionContent.selectionBoundsInPixels(it, width, height) } ?: PixelRect(0, 0, width, height)
        if (bounds.isEmpty) return null
        val size = surface.tileSize
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            shader = GradientShaderFactory.create(definition, startX, startY, endX, endY)
            isDither = definition.dither
        }
        val colors = IntArray(size * size)
        val scratch = FloatArray(4)
        val transaction = surface.beginWrite("gradient")
        try {
            for (row in bounds.top / size..(bounds.bottom - 1) / size) for (column in bounds.left / size..(bounds.right - 1) / size) {
                val left = column * size
                val top = row * size
                val area = PixelRect(left, top, minOf(left + size, width), minOf(top + size, height)).intersect(bounds)
                if (area.isEmpty) continue
                bitmap.eraseColor(0)
                canvas.save()
                canvas.translate(-left.toFloat(), -top.toFloat())
                canvas.drawRect(left.toFloat(), top.toFloat(), (left + size).toFloat(), (top + size).toFloat(), paint)
                canvas.restore()
                bitmap.getPixels(colors, 0, size, 0, 0, size, size)
                val local = PixelRect(area.left - left, area.top - top, area.right - left, area.bottom - top)
                transaction.editTile(PixelTileKey(column, row), local) { values, stride ->
                    for (y in area.top until area.bottom) for (x in area.left until area.right) {
                        val coverage = selection?.let { RasterSelectionContent.selectionAlphaAtPixel(it, x, y, width, height) } ?: 255
                        val index = (y - top) * stride + x - left
                        val color = colors[(y - top) * size + x - left]
                        if (replace) {
                            values[index] = app.inkloom.color.TransparentInk.replace(values[index], premultiplied(color, 255), coverage)
                            continue
                        }
                        val pigment = premultiplied(color, coverage)
                        if (pigment == 0) continue
                        values[index] = StrokeBlend.composite(values[index], pigment, mode, preserveAlpha, scratch)
                    }
                }
            }
            return RasterSelectionEdit(transaction.commit(), bounds)
        } catch (failure: Throwable) {
            transaction.close()
            throw failure
        } finally {
            bitmap.recycle()
        }
    }

    /**
     * CSP's Start from center for a linear gradient: the drag's start is the gradient's middle, so it
     * runs from as far behind the start as the end is ahead. Other kinds already centre on the start.
     */
    fun startPoint(start: app.inkloom.document.ShapePoint, end: app.inkloom.document.ShapePoint, fromCenter: Boolean,
                   kind: app.inkloom.document.GradientKind): app.inkloom.document.ShapePoint =
        if (fromCenter && kind == app.inkloom.document.GradientKind.LINEAR) app.inkloom.document.ShapePoint(2f * start.x - end.x, 2f * start.y - end.y)
        else start

    /**
     * Contour line paint's colours ([result], worked out on a [sampleWidth] by [sampleHeight] copy of
     * the page) painted into [surface] with a blending mode, sampled smoothly up to the layer's pixels.
     */
    fun paintColors(
        surface: PixelTileSurface,
        result: app.inkloom.engine.v5.fill.ContourLinePaint.Result,
        mode: BrushBlendMode,
        selection: MaskTileSurfaceSnapshot?,
        preserveAlpha: Boolean,
    ): RasterSelectionEdit? {
        if (surface.pixelFormat != PixelTileFormat.PREMULTIPLIED_SRGB_8888) return null
        val width = surface.logicalWidth
        val height = surface.logicalHeight
        val scaleX = result.pageWidth / width.toFloat()
        val scaleY = result.pageHeight / height.toFloat()
        val bounds = PixelRect((result.left / scaleX).toInt().coerceIn(0, width), (result.top / scaleY).toInt().coerceIn(0, height),
            ((result.right + 1) / scaleX).toInt().coerceIn(0, width), ((result.bottom + 1) / scaleY).toInt().coerceIn(0, height))
            .let { area -> selection?.let { RasterSelectionContent.selectionBoundsInPixels(it, width, height)?.let(area::intersect) } ?: area }
        if (bounds.isEmpty) return null
        val size = surface.tileSize
        val scratch = FloatArray(4)
        val transaction = surface.beginWrite("contour line paint")
        try {
            for (row in bounds.top / size..(bounds.bottom - 1) / size) for (column in bounds.left / size..(bounds.right - 1) / size) {
                val left = column * size
                val top = row * size
                val area = PixelRect(left, top, minOf(left + size, width), minOf(top + size, height)).intersect(bounds)
                if (area.isEmpty) continue
                val local = PixelRect(area.left - left, area.top - top, area.right - left, area.bottom - top)
                transaction.editTile(PixelTileKey(column, row), local) { values, stride ->
                    for (y in area.top until area.bottom) for (x in area.left until area.right) {
                        val color = sampledColor(result, (x + .5f) * scaleX - .5f, (y + .5f) * scaleY - .5f)
                        if (color == 0) continue
                        val coverage = selection?.let { RasterSelectionContent.selectionAlphaAtPixel(it, x, y, width, height) } ?: 255
                        val pigment = premultiplied(color, coverage)
                        if (pigment == 0) continue
                        val index = (y - top) * stride + x - left
                        values[index] = StrokeBlend.composite(values[index], pigment, mode, preserveAlpha, scratch)
                    }
                }
            }
            return RasterSelectionEdit(transaction.commit(), bounds)
        } catch (failure: Throwable) {
            transaction.close()
            throw failure
        }
    }

    /** Bilinear inside the painted area; at its edge the nearest painted sample, so nothing bleeds past it. */
    internal fun sampledColor(result: app.inkloom.engine.v5.fill.ContourLinePaint.Result, pageX: Float, pageY: Float): Int {
        val w = result.width; val h = result.height
        // The result may be a crop of the page; nothing is painted outside it.
        val sx = pageX - result.originX; val sy = pageY - result.originY
        if (sx < -.5f || sy < -.5f || sx >= w - .5f || sy >= h - .5f) return 0
        val nearest = result.colors[sy.roundToIntIn(h) * w + sx.roundToIntIn(w)]
        if (nearest == 0) return 0
        val x0 = sx.toInt().coerceIn(0, w - 1); val y0 = sy.toInt().coerceIn(0, h - 1)
        val x1 = (x0 + 1).coerceAtMost(w - 1); val y1 = (y0 + 1).coerceAtMost(h - 1)
        val c00 = result.colors[y0 * w + x0]; val c10 = result.colors[y0 * w + x1]
        val c01 = result.colors[y1 * w + x0]; val c11 = result.colors[y1 * w + x1]
        if (c00 == 0 || c10 == 0 || c01 == 0 || c11 == 0) return nearest
        val fx = (sx - x0).coerceIn(0f, 1f); val fy = (sy - y0).coerceIn(0f, 1f)
        fun channel(shift: Int): Int {
            fun v(c: Int) = (c ushr shift) and 0xff
            val top = v(c00) + (v(c10) - v(c00)) * fx
            val bottom = v(c01) + (v(c11) - v(c01)) * fx
            return (top + (bottom - top) * fy + .5f).toInt().coerceIn(0, 255)
        }
        return (channel(24) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    private fun Float.roundToIntIn(size: Int) = (this + .5f).toInt().coerceIn(0, size - 1)

    /** Straight ARGB scaled by [coverage] (0..255), premultiplied. */
    internal fun premultiplied(color: Int, coverage: Int): Int {
        val alpha = (color ushr 24) * coverage / 255
        if (alpha == 0) return 0
        fun channel(shift: Int) = ((color ushr shift and 0xff) * alpha + 127) / 255
        return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
