package app.inkloom.ui

import android.graphics.Bitmap
import app.inkloom.document.UnfilledArea

/** Paint unfilled area on the canvas: [traced] (a crop at [left], [top] of [reference]) cut down to the unpainted pixels. */
internal object UnfilledAreaMask {
    fun keepUnfilled(traced: Bitmap, reference: Bitmap, left: Int, top: Int, tolerance: Float, growPixels: Int, closeGapPixels: Int = 0) {
        try {
            val w = traced.width; val h = traced.height
            val mask = IntArray(w * h).also { traced.getPixels(it, 0, w, 0, 0, w, h) }
            val refer = IntArray(w * h).also { reference.getPixels(it, 0, w, left, top, w.coerceAtMost(reference.width - left), h.coerceAtMost(reference.height - top)) }
            traced.setPixels(UnfilledArea.coverage(mask, refer, w, h, tolerance, growPixels, closeGapPixels), 0, w, 0, 0, w, h)
        } finally { reference.recycle() }
    }
}
