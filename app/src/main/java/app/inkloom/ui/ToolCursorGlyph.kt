package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.model.EditorTool

/** Original monochrome glyphs. The contact origin is never displaced by the tool badge. */
internal class ToolCursorGlyph {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val pipette = Path().apply {
        moveTo(3f, 19f); lineTo(5f, 14f); lineTo(15f, 4f); lineTo(19f, 8f)
        lineTo(9f, 18f); close()
        moveTo(13f, 2f); lineTo(21f, 10f)
        moveTo(16f, 5f); lineTo(20f, 1f); lineTo(23f, 4f); lineTo(19f, 8f)
    }
    private val bucket = Path().apply {
        moveTo(2f, 11f); lineTo(11f, 2f); lineTo(20f, 11f); lineTo(11f, 20f); close()
        moveTo(5f, 11f); lineTo(17f, 11f)
        moveTo(8f, 5f); lineTo(8f, 0f)
        moveTo(22f, 12f); cubicTo(16f, 20f, 27f, 20f, 22f, 12f)
    }
    private val gradient = Path().apply {
        addRect(2f, 2f, 22f, 20f, Path.Direction.CW)
        for (x in intArrayOf(5, 7, 9, 12, 16)) { moveTo(x.toFloat(), 5f); lineTo(x.toFloat(), 17f) }
    }
    private val magnifier = Path().apply {
        addCircle(10f, 10f, 7f, Path.Direction.CW)
        moveTo(15f, 15f); lineTo(21f, 21f)
        moveTo(10f, 7f); lineTo(10f, 13f); moveTo(7f, 10f); lineTo(13f, 10f)
    }
    private val hand = Path().apply {
        moveTo(7f, 13f); lineTo(7f, 6f); moveTo(10f, 12f); lineTo(10f, 4f)
        moveTo(13f, 12f); lineTo(13f, 5f); moveTo(16f, 12f); lineTo(16f, 7f)
        moveTo(16f, 12f); lineTo(16f, 15f); cubicTo(16f, 19f, 13f, 21f, 10f, 21f)
        cubicTo(7f, 21f, 5f, 19f, 3f, 15f); lineTo(4f, 13f); lineTo(7f, 15f)
    }
    private val rotate = Path().apply {
        addArc(4f, 4f, 20f, 20f, -60f, 300f)
        moveTo(16f, 2f); lineTo(17f, 6.5f); lineTo(12.5f, 7.5f)
    }
    private val moveLayer = Path().apply {
        moveTo(12f, 2f); lineTo(12f, 22f); moveTo(2f, 12f); lineTo(22f, 12f)
        moveTo(9f, 5f); lineTo(12f, 2f); lineTo(15f, 5f); moveTo(9f, 19f); lineTo(12f, 22f); lineTo(15f, 19f)
        moveTo(5f, 9f); lineTo(2f, 12f); lineTo(5f, 15f); moveTo(19f, 9f); lineTo(22f, 12f); lineTo(19f, 15f)
    }
    fun draw(canvas: Canvas, code: Int, x: Float, y: Float, density: Float): Boolean {
        when (code) {
            NONE -> return true
            SIGHT, DOT -> { drawMark(canvas, code, x, y, density); return true }
        }
        val path = when (code) {
            1 -> pipette; 2 -> bucket; 3 -> gradient
            4 -> magnifier; 5 -> hand; 6 -> rotate; 7 -> moveLayer
            else -> return false
        }
        val save = canvas.save()
        canvas.translate(x, y)
        canvas.scale(density, density)
        // Small cross locates the sampled/fill pixel; badge sits clear of it.
        repeat(2) { pass ->
            val outer = pass == 0
            paint.color = if (outer) Color.WHITE else Color.BLACK
            paint.strokeWidth = if (outer) 3.5f else 1.4f
            canvas.drawLine(-3f, 0f, 3f, 0f, paint)
            canvas.drawLine(0f, -3f, 0f, 3f, paint)
            canvas.save()
            canvas.translate(7f, -29f)
            canvas.drawPath(path, paint)
            canvas.restore()
        }
        canvas.restoreToCount(save)
        return true
    }
    /** CSP's Sight (a cross with an open centre) and Single pixel dot. */
    private fun drawMark(canvas: Canvas, code: Int, x: Float, y: Float, density: Float) {
        val save = canvas.save()
        canvas.translate(x, y)
        canvas.scale(density, density)
        repeat(2) { pass ->
            val outer = pass == 0
            paint.color = if (outer) Color.WHITE else Color.BLACK
            paint.strokeWidth = if (outer) 3.2f else 1.2f
            if (code == SIGHT) {
                canvas.drawLine(-9f, 0f, -2.5f, 0f, paint); canvas.drawLine(2.5f, 0f, 9f, 0f, paint)
                canvas.drawLine(0f, -9f, 0f, -2.5f, paint); canvas.drawLine(0f, 2.5f, 0f, 9f, paint)
            } else canvas.drawPoint(0f, 0f, paint)
        }
        canvas.restoreToCount(save)
    }

    companion object {
        const val SIGHT = 8
        const val DOT = 9
        const val NONE = 10

        /** The Preferences > Cursor settings both cursor renderers follow; the editor sets them. */
        @Volatile var preferences: app.inkloom.settings.CanvasPreferences = app.inkloom.settings.CanvasPreferences()

        /** CSP's cursor tool type of [tool]. Pen, pencil, brush, airbrush and decoration are one Inkloom tool, so one type. */
        fun cursorType(tool: EditorTool): app.inkloom.settings.CursorToolType = when (tool) {
            EditorTool.PEN, EditorTool.HIGHLIGHTER -> app.inkloom.settings.CursorToolType.PEN
            EditorTool.SMUDGE, EditorTool.LIQUIFY -> app.inkloom.settings.CursorToolType.BRUSH
            EditorTool.ERASER -> app.inkloom.settings.CursorToolType.ERASER
            EditorTool.FILL -> app.inkloom.settings.CursorToolType.FILL
            EditorTool.EYEDROPPER, EditorTool.LASER -> app.inkloom.settings.CursorToolType.VIEW
            EditorTool.CORRECT_LINE -> app.inkloom.settings.CursorToolType.CORRECT_LINE
            else -> app.inkloom.settings.CursorToolType.FIGURE
        }

        /** The glyph for [tool], or for the view tool picked over it (Zoom, Hand, Rotate, Move layer), by the cursor shape chosen for its type. */
        fun code(tool: EditorTool, view: app.inkloom.settings.ViewToolKind? = ViewToolSelection.current): Int = when (view) {
            app.inkloom.settings.ViewToolKind.ZOOM -> 4
            app.inkloom.settings.ViewToolKind.HAND -> 5
            app.inkloom.settings.ViewToolKind.ROTATE -> 6
            app.inkloom.settings.ViewToolKind.MOVE_LAYER -> 7
            null -> when (preferences.cursor(cursorType(tool))) {
                app.inkloom.settings.CursorShape.TOOL -> toolCode(tool)
                app.inkloom.settings.CursorShape.BRUSH_SIZE -> 0
                app.inkloom.settings.CursorShape.SIGHT -> SIGHT
                app.inkloom.settings.CursorShape.DOT -> DOT
                app.inkloom.settings.CursorShape.NONE -> NONE
            }
        }

        /**
         * CSP's Additional display when the brush-size cursor is small: a dot at the centre, or a
         * line along the tip's direction, when the outline is [widthPx] x [heightPx] screen pixels
         * and smaller than the chosen size. [scale] turns screen pixels into the canvas's units.
         */
        fun drawSmallMark(canvas: Canvas, paint: Paint, x: Float, y: Float, widthPx: Float, heightPx: Float, rotationDegrees: Float,
                          scale: Float, density: Float) {
            val prefs = preferences
            if (prefs.smallCursor == app.inkloom.settings.SmallCursorDisplay.NONE) return
            if (minOf(widthPx, heightPx) >= prefs.smallCursorBelowDp * density) return
            val style = paint.style
            if (prefs.smallCursor == app.inkloom.settings.SmallCursorDisplay.LINE) {
                val save = canvas.save()
                canvas.rotate(rotationDegrees, x, y)
                paint.style = Paint.Style.STROKE
                repeat(2) { pass ->
                    paint.color = if (pass == 0) Color.WHITE else Color.BLACK
                    paint.strokeWidth = (if (pass == 0) 3.5f else 1.5f) * scale
                    canvas.drawLine(x - 7f * scale, y, x + 7f * scale, y, paint)
                }
                canvas.restoreToCount(save)
            } else {
                paint.style = Paint.Style.FILL
                paint.color = Color.WHITE
                canvas.drawCircle(x, y, 3f * scale, paint)
                paint.color = Color.BLACK
                canvas.drawCircle(x, y, 1.5f * scale, paint)
            }
            paint.style = style
        }

        private fun toolCode(tool: EditorTool): Int = when (tool) {
            EditorTool.EYEDROPPER -> 1
            EditorTool.FILL -> 2
            EditorTool.GRADIENT -> 3
            else -> 0
        }
    }
}
