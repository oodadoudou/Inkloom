package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorLinePick

/**
 * CSP's Object tool on a vector layer: the lines picked on one layer. A tap picks the line under
 * it (adding toggles it), a tap away from lines clears. Picked lines draw highlighted with their
 * control points as handles.
 */
internal class VectorLinePicker {
    private var layerId: String? = null
    private var ids: Set<String> = emptySet()
    /** Told the picked ids whenever they change. */
    var onChanged: (Set<String>) -> Unit = {}

    /** Picks at (px, py) in frame pixels on [layer]'s lines; returns the ids now picked. */
    fun pick(layer: String, content: VectorLayerContent, frame: VectorFrame, px: Float, py: Float, slop: Float, adding: Boolean): Set<String> {
        val before = current(layer, content)
        val next = VectorLinePick.toggled(before, VectorLinePick.hit(content, frame, px, py, slop), adding)
        layerId = layer; ids = next
        if (next != before) onChanged(next)
        return next
    }

    /** The picked lines still on [layer]; empty when another layer was picked on. */
    fun current(layer: String, content: VectorLayerContent?): Set<String> {
        if (layer != layerId || content == null) return emptySet()
        val present = content.strokes.mapTo(hashSetOf()) { it.id }
        return ids.filterTo(linkedSetOf()) { it in present }
    }

    fun clear() {
        if (ids.isEmpty()) return
        ids = emptySet(); layerId = null
        onChanged(ids)
    }

    /** Highlights the picked lines of [content] and their handles, in page view coordinates. */
    fun draw(canvas: Canvas, layer: String, content: VectorLayerContent?, frame: VectorFrame, viewWidth: Int, viewHeight: Int, scale: Float) {
        val picked = current(layer, content)
        if (content == null || picked.isEmpty()) return
        val sx = viewWidth / frame.width.toFloat(); val sy = viewHeight / frame.height.toFloat()
        linePaint.strokeWidth = 1.5f * scale
        content.strokes.filter { it.id in picked }.forEach { stroke ->
            val path = Path()
            for (i in 0 until stroke.pointCount) {
                val x = frame.pixelX(stroke.x(i)) * sx; val y = frame.pixelY(stroke.y(i)) * sy
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
        }
        val half = 3.5f * scale
        handleOutline.strokeWidth = 1.2f * scale
        VectorLinePick.handles(content, frame, picked).forEach { (x, y) ->
            canvas.drawRect(x * sx - half, y * sy - half, x * sx + half, y * sy + half, handleFill)
            canvas.drawRect(x * sx - half, y * sy - half, x * sx + half, y * sy + half, handleOutline)
        }
    }

    private companion object {
        const val ACCENT = 0xFF2F80ED.toInt()
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT; style = Paint.Style.STROKE }
        val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }
        val handleOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ACCENT; style = Paint.Style.STROKE }
    }
}
