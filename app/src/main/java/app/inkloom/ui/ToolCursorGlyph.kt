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
    companion object {
        /** The glyph for [tool], or for the view tool picked over it (Zoom, Hand, Rotate, Move layer). */
        fun code(tool: EditorTool, view: app.inkloom.settings.ViewToolKind? = ViewToolSelection.current): Int = when (view) {
            app.inkloom.settings.ViewToolKind.ZOOM -> 4
            app.inkloom.settings.ViewToolKind.HAND -> 5
            app.inkloom.settings.ViewToolKind.ROTATE -> 6
            app.inkloom.settings.ViewToolKind.MOVE_LAYER -> 7
            null -> toolCode(tool)
        }

        private fun toolCode(tool: EditorTool): Int = when (tool) {
            EditorTool.EYEDROPPER -> 1
            EditorTool.FILL -> 2
            EditorTool.GRADIENT -> 3
            else -> 0
        }
    }
}
