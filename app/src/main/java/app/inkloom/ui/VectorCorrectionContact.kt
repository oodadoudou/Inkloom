package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.CorrectLineMode
import app.inkloom.document.VectorCorrection
import app.inkloom.document.VectorCorrectionGesture
import app.inkloom.document.VectorFrame
import app.inkloom.document.VectorGesturePath
import app.inkloom.document.VectorLayerContent
import app.inkloom.document.VectorStroke
import java.util.Collections
import java.util.IdentityHashMap

/**
 * One Correct line contact on a vector layer. It collects the path in frame pixels, previews the
 * corrected lines as thin centre lines, and yields the edit to commit when the pen lifts.
 */
internal class VectorCorrectionContact(
    val layerId: String,
    private val mode: CorrectLineMode,
    val frame: VectorFrame,
    private val before: VectorLayerContent,
    private val brushRadius: Float,
    private val reach: Float,
    private val amount: Float,
    private val penDiameter: Float,
    private val penMinimumScale: Float,
    private val options: app.inkloom.settings.VectorEditOptions = app.inkloom.settings.VectorEditOptions(),
) {
    private val points = ArrayList<Float>()
    private var preview: List<VectorStroke>? = null

    /** Adds a spot given as fractions of the page view. */
    fun add(fractionX: Float, fractionY: Float, pressure: Float) {
        val x = fractionX * frame.width; val y = fractionY * frame.height
        if (points.size >= 3 && points[points.size - 3] == x && points[points.size - 2] == y) return
        points += x; points += y; points += pressure.coerceIn(0f, 1f)
        preview = null
    }

    /** The corrected lines of [content]; [content] itself when nothing changes. */
    fun applyTo(content: VectorLayerContent, frame: VectorFrame): VectorLayerContent =
        if (points.isEmpty()) content else VectorCorrection.apply(content, frame, mode,
            VectorCorrectionGesture(VectorGesturePath(points.toList()), brushRadius, reach, amount, penDiameter, penMinimumScale, options))

    /** Draws the path and the lines it would change, in page view coordinates. */
    fun draw(canvas: Canvas, viewWidth: Int, viewHeight: Int, strokeWidth: Float) {
        if (points.isEmpty()) return
        val sx = viewWidth / frame.width.toFloat(); val sy = viewHeight / frame.height.toFloat()
        val changed = preview ?: changedStrokes().also { preview = it }
        linePaint.strokeWidth = strokeWidth
        changed.forEach { stroke ->
            val path = Path()
            for (i in 0 until stroke.pointCount) {
                val x = frame.pixelX(stroke.x(i)) * sx; val y = frame.pixelY(stroke.y(i)) * sy
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, linePaint)
        }
        pathPaint.strokeWidth = strokeWidth
        val gesture = Path()
        for (i in 0 until points.size / 3) {
            val x = points[i * 3] * sx; val y = points[i * 3 + 1] * sy
            if (i == 0) gesture.moveTo(x, y) else gesture.lineTo(x, y)
        }
        canvas.drawPath(gesture, pathPaint)
    }

    private fun changedStrokes(): List<VectorStroke> {
        val after = applyTo(before, frame)
        val old = Collections.newSetFromMap(IdentityHashMap<VectorStroke, Boolean>()).apply { addAll(before.strokes) }
        return after.strokes.filterNot(old::contains)
    }

    private companion object {
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(20, 110, 220); alpha = 220; style = Paint.Style.STROKE }
        val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(130, 130, 130); alpha = 150; style = Paint.Style.STROKE }
    }
}
