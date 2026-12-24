package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import app.inkloom.engine.v5.android.MaskTileCanvasRenderer
import app.inkloom.engine.v5.surface.MaskTileSurfaceSnapshot
import app.inkloom.engine.v5.surface.PixelTileSurface
import kotlin.math.abs

/** Something changed in the pixels an area is searched in, before the search. */
internal fun interface ReferenceMark {
    /** Draws on the part of a [pageWidth] x [pageHeight] page whose top-left corner is ([left], [top]), held by [target]. */
    fun draw(target: Bitmap, pageWidth: Int, pageHeight: Int, left: Int, top: Int)
}

/**
 * The selection drawn onto the pixels an area is searched in, as something the area cannot enter:
 * what is selected, or with [outside] all that is not. [opaque] draws it solid, for an area sought in
 * transparency; otherwise it is cut out, for one sought in colour.
 */
internal class ReferenceBarrier(val selection: MaskTileSurfaceSnapshot, private val opaque: Boolean, private val outside: Boolean = false) : ReferenceMark {
    override fun draw(target: Bitmap, pageWidth: Int, pageHeight: Int, left: Int, top: Int) {
        val canvas = Canvas(target)
        canvas.translate(-left.toFloat(), -top.toFloat())
        val page = RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat())
        if (outside) {
            // The part to stay open, cut from a solid sheet or kept from the pixels as they are.
            canvas.saveLayer(page, if (opaque) null else Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) })
            if (opaque) canvas.drawColor(Color.BLACK)
            MaskTileCanvasRenderer.draw(selection, canvas, page, Paint().apply { if (opaque) xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) })
            canvas.restore()
            return
        }
        val paint = Paint().apply {
            if (opaque) colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
            else xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        MaskTileCanvasRenderer.draw(selection, canvas, page, paint)
    }
}

/**
 * "Ignore filled areas": what [layer] holds in [color], the drawing colour, is no edge. It takes on the
 * look of the touched spot ([open]), so the area goes on through it: an earlier fill with too narrow a
 * leak prevention is not in the way of the next one. Paint of another layer over it still counts.
 */
internal class FilledPassage(private val layer: PixelTileSurface, private val color: Int, private val open: Int) : ReferenceMark {
    override fun draw(target: Bitmap, pageWidth: Int, pageHeight: Int, left: Int, top: Int) {
        val pixels = IntArray(target.width)
        for (row in 0 until target.height) {
            target.getPixels(pixels, 0, target.width, 0, row, target.width, 1)
            val y = (((top + row) + .5f) * layer.logicalHeight / pageHeight).toInt()
            if (y !in 0 until layer.logicalHeight) continue
            var changed = false
            for (column in pixels.indices) {
                val shown = pixels[column]
                if (shown == open || shown ushr 24 == 0) continue
                val x = (((left + column) + .5f) * layer.logicalWidth / pageWidth).toInt()
                if (x !in 0 until layer.logicalWidth || !passes(shown, layer.pixelAt(x, y))) continue
                pixels[column] = open
                changed = true
            }
            if (changed) target.setPixels(pixels, 0, target.width, 0, row, target.width, 1)
        }
    }

    /** Whether [paint] (the layer's, premultiplied) is the drawing colour, soft edges included, and all there is to see in [shown]. */
    private fun passes(shown: Int, paint: Int): Boolean {
        val alpha = paint ushr 24
        if (alpha == 0) return false
        val openAlpha = open ushr 24
        val shownAlpha = shown ushr 24
        for (shift in intArrayOf(16, 8, 0)) {
            val own = paint ushr shift and 255
            if (abs(own - (color ushr shift and 255) * alpha / 255) > SLACK) return false
            val expected = own + (open ushr shift and 255) * openAlpha / 255 * (255 - alpha) / 255
            if (abs(expected - (shown ushr shift and 255) * shownAlpha / 255) > SLACK) return false
        }
        return abs(alpha + openAlpha * (255 - alpha) / 255 - shownAlpha) <= SLACK
    }

    private companion object { const val SLACK = 4 }
}
