package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

/** Draws the figure placed so far, thin, with its points, while the next point is awaited. */
internal class FigureDraftPainter {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    /** [scaleX] and [scaleY] take surface pixels to view pixels; [unit] is one density pixel on screen. */
    fun draw(canvas: Canvas, figure: FigureToolController, scaleX: Float, scaleY: Float, color: Int, unit: Float) {
        val points = figure.draftPoints
        if (points.isEmpty()) return
        figure.draft?.let { outline ->
            path.reset(); path.moveTo(outline[0] * scaleX, outline[1] * scaleY)
            for (i in 1 until outline.size / 2) path.lineTo(outline[i * 2] * scaleX, outline[i * 2 + 1] * scaleY)
            line.color = color; line.alpha = 190; line.strokeWidth = 1.5f * unit
            canvas.drawPath(path, line)
        }
        for (i in 0 until points.size / 2) {
            val x = points[i * 2] * scaleX; val y = points[i * 2 + 1] * scaleY
            dot.color = color; canvas.drawCircle(x, y, 4f * unit, dot)
            dot.color = Color.WHITE; canvas.drawCircle(x, y, 2.5f * unit, dot)
        }
    }
}
