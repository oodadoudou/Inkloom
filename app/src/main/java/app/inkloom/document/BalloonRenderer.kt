package app.inkloom.document

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path

/** Draws a balloon's merged outline: the fill, then one line around body and tails together. */
object BalloonRenderer {
    fun draw(canvas: Canvas, balloon: PageElement.Balloon, left: Float, top: Float, width: Float, height: Float, scale: Float) {
        val outline = BalloonGeometry.outline(balloon, width, height)
        if (outline.size < 3) return
        val path = Path().apply {
            moveTo(left + outline[0].x, top + outline[0].y)
            for (index in 1 until outline.size) lineTo(left + outline[index].x, top + outline[index].y)
            close()
        }
        val alpha = balloon.opacity.coerceIn(0f, 1f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        paint.style = Paint.Style.FILL
        paint.color = balloon.fillArgb.toInt()
        paint.alpha = (paint.alpha * alpha).toInt()
        if (paint.alpha > 0) canvas.drawPath(path, paint)
        if (balloon.lineWidth <= 0f) return
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = balloon.lineWidth * scale
        paint.color = balloon.lineArgb.toInt()
        paint.alpha = (paint.alpha * alpha).toInt()
        canvas.drawPath(path, paint)
    }
}
