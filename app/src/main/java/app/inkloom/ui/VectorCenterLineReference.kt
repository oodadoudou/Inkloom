package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Color

/** Draws vector centre lines into a fill or automatic-selection reference image. */
internal object VectorCenterLineReference {
    /** Paints the set pixels of [mask] (the bitmap's size, row-major) opaque black. */
    fun draw(reference: Bitmap, mask: BooleanArray) {
        require(mask.size == reference.width * reference.height) { "The centre-line mask does not match the reference" }
        val pixels = IntArray(mask.size)
        reference.getPixels(pixels, 0, reference.width, 0, 0, reference.width, reference.height)
        var changed = false
        for (i in mask.indices) if (mask[i]) { pixels[i] = Color.BLACK; changed = true }
        if (changed) reference.setPixels(pixels, 0, reference.width, 0, 0, reference.width, reference.height)
    }
}
