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

/**
 * "Ignore what is selected": the selection drawn onto the pixels an area is searched in, as
 * something the area cannot enter. [opaque] draws it solid, for an area sought in transparency;
 * otherwise it is cut out, for one sought in colour.
 */
internal class ReferenceBarrier(val selection: MaskTileSurfaceSnapshot, private val opaque: Boolean) {
    /** Draws the part of a [pageWidth] x [pageHeight] page whose top-left corner is ([left], [top]) into [target]. */
    fun draw(target: Bitmap, pageWidth: Int, pageHeight: Int, left: Int, top: Int) {
        val canvas = Canvas(target)
        canvas.translate(-left.toFloat(), -top.toFloat())
        val paint = Paint().apply {
            if (opaque) colorFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
            else xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
        }
        MaskTileCanvasRenderer.draw(selection, canvas, RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()), paint)
    }
}
