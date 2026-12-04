package app.inkloom.ui

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.VectorStroke
import app.inkloom.document.VectorSvg

/** SVG code copied as text in another app. Preferences > Command decides whether it pastes as vector lines or as an image. */
internal object SvgClipboard {
    fun text(context: Context): String? = runCatching {
        val manager = context.getSystemService(ClipboardManager::class.java) ?: return null
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        clip.getItemAt(0).coerceToText(context)?.toString()?.takeIf { it.contains("<svg", ignoreCase = true) }
    }.getOrNull()

    /** The SVG's lines on a transparent [width] × [height] bitmap; null when it has none. */
    fun bitmap(svg: String, width: Int, height: Int): Bitmap? {
        if (width <= 0 || height <= 0) return null
        val strokes = VectorSvg.import(svg, width.toFloat(), height.toFloat()).ifEmpty { return null }
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        strokes.forEach { stroke -> draw(canvas, paint, stroke, width, height) }
        return bitmap
    }

    private fun draw(canvas: Canvas, paint: Paint, stroke: VectorStroke, width: Int, height: Int) {
        val points = stroke.points
        if (points.size < 6) return
        val path = Path().apply {
            moveTo(points[0] * width, points[1] * height)
            for (i in 3 until points.size - 2 step 3) lineTo(points[i] * width, points[i + 1] * height)
        }
        paint.color = stroke.colorArgb
        paint.alpha = (android.graphics.Color.alpha(stroke.colorArgb) * stroke.opacity).toInt().coerceIn(0, 255)
        paint.strokeWidth = stroke.diameter
        canvas.drawPath(path, paint)
    }
}
