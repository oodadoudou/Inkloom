package app.inkloom.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * Remove dust's and Select dust's area, in page fractions: a dragged box, or a lasso outline, or a
 * pen stroke [penRadius] (a fraction of the page width) wide. [box] bounds it either way.
 */
internal data class DustArea(val box: RectF, val outline: FloatArray? = null, val closed: Boolean = true, val penRadius: Float = 0f) {
    /** Coverage of the area over the [w] × [h] pixels at [left], [top] of a [pageW] × [pageH] pixel layer. */
    fun inside(left: Int, top: Int, w: Int, h: Int, pageW: Int, pageH: Int): BooleanArray {
        val points = outline ?: return BooleanArray(w * h) { true }
        val bitmap = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ALPHA_8)
        try {
            val path = Path()
            for (i in 0 until points.size / 2) {
                val x = points[i * 2] * pageW - left; val y = points[i * 2 + 1] * pageH - top
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            val paint = Paint().apply { isAntiAlias = false }
            if (closed) { path.close(); paint.style = Paint.Style.FILL }
            else { paint.style = Paint.Style.STROKE; paint.strokeWidth = (penRadius * 2f * pageW).coerceAtLeast(1f); paint.strokeCap = Paint.Cap.ROUND; paint.strokeJoin = Paint.Join.ROUND }
            Canvas(bitmap).drawPath(path, paint)
            val alpha = ByteArray(w * h)
            bitmap.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(alpha))
            return BooleanArray(w * h) { alpha[it].toInt() != 0 }
        } finally { bitmap.recycle() }
    }

    companion object {
        /** An outline drawn as page fractions; null when it covers nothing. */
        fun of(points: List<Float>, closed: Boolean, penRadius: Float, pageAspect: Float): DustArea? {
            if (points.size < 4) return null
            val xs = points.filterIndexed { i, _ -> i % 2 == 0 }; val ys = points.filterIndexed { i, _ -> i % 2 == 1 }
            val rx = if (closed) 0f else penRadius; val ry = rx * pageAspect
            val box = RectF((xs.min() - rx).coerceIn(0f, 1f), (ys.min() - ry).coerceIn(0f, 1f), (xs.max() + rx).coerceIn(0f, 1f), (ys.max() + ry).coerceIn(0f, 1f))
            if (box.width() <= 0f || box.height() <= 0f) return null
            return DustArea(box, points.toFloatArray(), closed, penRadius)
        }
    }
}
