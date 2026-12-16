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
    /** Redraw's Stabilization and Post correction, begun for this contact; null for the other modes. */
    private val pen: PenStrokeInput? = null,
    /** The drawing colour, for Change colour. */
    private val penColorArgb: Int = 0xFF000000.toInt(),
) {
    private val points = ArrayList<Float>()
    private var preview: List<VectorStroke>? = null

    /** Adds a spot given as fractions of the page view. */
    fun add(fractionX: Float, fractionY: Float, pressure: Float) {
        val (x, y) = (fractionX * frame.width to fractionY * frame.height).let { (px, py) -> pen?.steady(px, py) ?: (px to py) }
        if (points.size >= 3 && points[points.size - 3] == x && points[points.size - 2] == y) return
        points += x; points += y; points += pressure.coerceIn(0f, 1f)
        preview = null
    }

    /** The pen has lifted: the drawn path takes Post correction, pressures kept by position. */
    fun finishStroke() {
        val input = pen ?: return
        val count = points.size / 3
        if (count < 3) return
        val xy = input.corrected(List(count) { points[it * 3] to points[it * 3 + 1] })
        if (xy.size < 2) return
        val pressures = List(count) { points[it * 3 + 2] }
        points.clear()
        xy.forEachIndexed { i, (x, y) -> points += x; points += y; points += pressures[(i * (count - 1)) / (xy.size - 1).coerceAtLeast(1)] }
        preview = null
    }

    /** The corrected lines of [content]; [content] itself when nothing changes. */
    fun applyTo(content: VectorLayerContent, frame: VectorFrame): VectorLayerContent =
        if (points.isEmpty()) content else VectorCorrection.apply(content, frame, mode,
            VectorCorrectionGesture(VectorGesturePath(points.toList()), brushRadius, reach, amount, penDiameter, penMinimumScale, options, penColorArgb))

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

/** Correct line modes that act on one line (the one picked), not on every line the brush passes. */
internal val CorrectLineMode.picksOneLine: Boolean
    get() = this == CorrectLineMode.CONTROL_POINTS || this == CorrectLineMode.PRESSURE || this == CorrectLineMode.PINCH || this == CorrectLineMode.CONNECT || this == CorrectLineMode.REDRAW_LINE
