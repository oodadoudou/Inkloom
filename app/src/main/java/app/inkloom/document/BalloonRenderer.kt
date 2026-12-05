package app.inkloom.document

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Region
import android.os.Build

/**
 * Draws a balloon's merged outline: the fill, then one line around body and tails together. With
 * [page], balloons overlapping it on the same layer combine as in CSP: its line is left out inside
 * them, so the balloons read as one. A Rough rounded balloon's line is painted by [RoughBalloonLine].
 */
object BalloonRenderer {
    fun draw(canvas: Canvas, balloon: PageElement.Balloon, left: Float, top: Float, width: Float, height: Float, scale: Float, page: InkPage? = null) {
        balloon.flash?.let { FlashBalloon.draw(canvas, balloon, it, left, top, width, height); return }
        val outlines = BalloonGeometry.outlines(balloon, width, height).filter { it.size >= 3 }
        if (outlines.isEmpty()) return
        val path = path(outlines, left, top, 1f, 1f)
        val alpha = balloon.opacity.coerceIn(0f, 1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND; isAntiAlias = balloon.antiAlias > 0 }
        paint.style = Paint.Style.FILL
        paint.color = balloon.fillArgb.toInt()
        paint.alpha = (paint.alpha * alpha).toInt()
        if (paint.alpha > 0) canvas.drawPath(path, paint)
        if (balloon.lineWidth <= 0f) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = balloon.lineWidth * scale
        paint.color = balloon.lineArgb.toInt()
        paint.alpha = (paint.alpha * alpha).toInt()
        val rough = if (balloon.roughLine) runCatching { RoughBalloonLine.bitmap(balloon, outlines, width, height, scale) }.getOrNull() else null
        fun line() {
            if (rough == null) canvas.drawPath(path, paint)
            else canvas.drawBitmap(rough.first, left - rough.second, top - rough.second, Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = (255 * alpha).toInt() })
        }
        val others = page?.let { BalloonGeometry.neighbours(it, balloon) }.orEmpty().filter { it.size >= 3 }
        if (others.isEmpty()) { line(); return }
        canvas.save()
        val inside = path(others, left, top, width / balloon.width.coerceAtLeast(1f), height / balloon.height.coerceAtLeast(1f))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) canvas.clipOutPath(inside)
        else @Suppress("DEPRECATION") canvas.clipPath(inside, Region.Op.DIFFERENCE)
        line()
        canvas.restore()
    }

    private fun path(outlines: List<List<ShapeVertex>>, left: Float, top: Float, sx: Float, sy: Float) = Path().apply {
        fillType = Path.FillType.WINDING
        outlines.forEach { outline ->
            moveTo(left + outline[0].x * sx, top + outline[0].y * sy)
            for (index in 1 until outline.size) lineTo(left + outline[index].x * sx, top + outline[index].y * sy)
            close()
        }
    }
}
