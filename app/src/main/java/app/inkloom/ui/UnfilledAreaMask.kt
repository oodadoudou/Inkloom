package app.inkloom.ui

import android.graphics.Bitmap
import app.inkloom.document.UnfilledArea

/** Paint unfilled area on the canvas: [traced] cut down to the pixels its reference leaves unpainted. */
internal object UnfilledAreaMask {
    /** [reference]: the reference's unpremultiplied colours under [traced], the same size. */
    fun keepUnfilled(traced: Bitmap, reference: IntArray, tolerance: Float, growPixels: Int, closeGapPixels: Int = 0) {
        val w = traced.width; val h = traced.height
        val mask = IntArray(w * h).also { traced.getPixels(it, 0, w, 0, 0, w, h) }
        traced.setPixels(UnfilledArea.coverage(mask, reference, w, h, tolerance, growPixels, closeGapPixels), 0, w, 0, 0, w, h)
    }
}
