package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path

/** A figure line's width while it is made: its own [lineWidth] under Line preview, else a thin line [unit]s wide. */
internal fun figurePreviewWidth(lineWidth: Float, unit: Float): Float =
    if (ActiveCanvasPreferences.value.tool.figureGuidelines.linePreview) lineWidth.coerceAtLeast(.1f) else 1.5f * unit

/** Draws the figure placed so far, as CSP's Figure tool guidelines say, while the next point is awaited. */
internal class FigureDraftPainter {
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    /** The inside of [outline] (surface pixels) in [color] at [opacity], as the fill will land. */
    fun drawFill(canvas: Canvas, outline: FloatArray, scaleX: Float, scaleY: Float, color: Int, opacity: Float) {
        if (outline.size < 6) return
        path.reset(); path.moveTo(outline[0] * scaleX, outline[1] * scaleY)
        for (i in 1 until outline.size / 2) path.lineTo(outline[i * 2] * scaleX, outline[i * 2 + 1] * scaleY)
        path.close()
        fill.color = color; fill.alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).toInt()
        canvas.drawPath(path, fill)
    }

    /**
     * [scaleX] and [scaleY] take surface pixels to view pixels; [unit] is one density pixel on screen;
     * [lineWidth] is the line's own width in view pixels, which Line preview shows.
     */
    fun draw(canvas: Canvas, figure: FigureToolController, scaleX: Float, scaleY: Float, color: Int, unit: Float, lineWidth: Float) {
        val guidelines = ActiveCanvasPreferences.value.tool.figureGuidelines
        val points = figure.draftPoints
        if (points.isEmpty()) return
        figure.draft?.let { outline ->
            path.reset(); path.moveTo(outline[0] * scaleX, outline[1] * scaleY)
            for (i in 1 until outline.size / 2) path.lineTo(outline[i * 2] * scaleX, outline[i * 2 + 1] * scaleY)
            line.color = color; line.alpha = if (guidelines.linePreview) 255 else 190; line.strokeWidth = figurePreviewWidth(lineWidth, unit)
            canvas.drawPath(path, line)
        }
        if (!guidelines.points) return
        // A Bezier curve's handles: a thin line through each anchor, with a knob at each end to drag.
        val handles = figure.draftHandles
        if (handles.size == points.size) for (i in 0 until points.size / 2) {
            val hx = handles[i * 2]; val hy = handles[i * 2 + 1]
            if (hx == 0f && hy == 0f) continue
            val ax = points[i * 2]; val ay = points[i * 2 + 1]
            line.color = color; line.alpha = 150; line.strokeWidth = 1f * unit
            canvas.drawLine((ax - hx) * scaleX, (ay - hy) * scaleY, (ax + hx) * scaleX, (ay + hy) * scaleY, line)
            for (sign in listOf(-1f, 1f)) {
                dot.color = color; canvas.drawCircle((ax + hx * sign) * scaleX, (ay + hy * sign) * scaleY, 3f * unit, dot)
            }
        }
        for (i in 0 until points.size / 2) {
            val x = points[i * 2] * scaleX; val y = points[i * 2 + 1] * scaleY
            dot.color = color; canvas.drawCircle(x, y, 4f * unit, dot)
            dot.color = Color.WHITE; canvas.drawCircle(x, y, 2.5f * unit, dot)
        }
    }
}
