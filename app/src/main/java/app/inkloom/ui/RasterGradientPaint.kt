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

    /** Straight ARGB scaled by [coverage] (0..255), premultiplied. */
    internal fun premultiplied(color: Int, coverage: Int): Int {
        val alpha = (color ushr 24) * coverage / 255
        if (alpha == 0) return 0
        fun channel(shift: Int) = ((color ushr shift and 0xff) * alpha + 127) / 255
        return (alpha shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
