package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.EffectLineKind
import app.inkloom.settings.EffectLineTool
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A reference line drawn with an effect line sub tool, in page fractions. */
internal sealed interface EffectLineGesture {
    /** The ellipse focus and flash lines start on: centre and half sizes. */
    data class Ellipse(val centerX: Float, val centerY: Float, val halfWidth: Float, val halfHeight: Float) : EffectLineGesture
    /** Dark focus lines (curved): the closed reference curve, x, y, …. */
    data class Curve(val points: List<Float>) : EffectLineGesture
    /** Speed lines with Curve set to Spline: the open reference curve, x, y, …. */
    data class Spline(val points: List<Float>) : EffectLineGesture
    /** Speed lines: the reference line the lines cross. */
    data class Line(val x0: Float, val y0: Float, val x1: Float, val y1: Float) : EffectLineGesture
}

/**
 * The Comic tool's effect line sub tools on the canvas, as CSP draws them: focus and flash lines
 * take an ellipse dragged from its centre (or corner to corner), Dark focus lines (curved) take tapped
 * curve points closed on the first, speed lines take a dragged reference line. Points are canvas page
 * pixels, as the frame tool gets them.
 */
internal class EffectLineToolController(private val density: Float) {
    var tool: EffectLineTool? = null
    var fromCenter = true
    var aspect = false
    /** Speed lines' Curve is Spline: tapped points, finished by tapping the last one again. */
    var spline = false
    var onGesture: (EffectLineGesture) -> Unit = {}
    var onChanged: () -> Unit = {}

    val active: Boolean get() = tool != null

    private var dragging = false
    private var startX = 0f; private var startY = 0f
    private var currentX = 0f; private var currentY = 0f
    private val curve = ArrayList<Pair<Float, Float>>()

    fun down(x: Float, y: Float) {
        startX = x; startY = y; currentX = x; currentY = y
        dragging = true
        onChanged()
    }

    fun move(x: Float, y: Float) {
        if (!dragging) return
        currentX = x; currentY = y
        onChanged()
    }

    fun up(x: Float, y: Float, width: Float, height: Float, scale: Float) {
        if (!dragging) return
        dragging = false; currentX = x; currentY = y
        val tool = tool ?: return
        val tap = hypot(x - startX, y - startY) < dragStartSlopPx() / scale
        when {
            tool.curvedReference -> {
                val reach = CLOSE_DP * density / scale
                val first = curve.firstOrNull()
                if (first != null && curve.size >= 3 && hypot(x - first.first, y - first.second) <= reach) {
                    onGesture(EffectLineGesture.Curve(curve.flatMap { (px, py) -> listOf(px / width, py / height) }))
                    curve.clear()
                } else if (curve.lastOrNull()?.let { hypot(x - it.first, y - it.second) <= reach } != true) curve += x to y
            }
            spline -> {
                val reach = CLOSE_DP * density / scale
                val last = curve.lastOrNull()
                if (last != null && hypot(x - last.first, y - last.second) <= reach) {
                    if (curve.size >= 2) onGesture(EffectLineGesture.Spline(curve.flatMap { (px, py) -> listOf(px / width, py / height) }))
                    curve.clear()
                } else curve += x to y
            }
            tap -> Unit
            tool.kind == EffectLineKind.SPEED -> onGesture(EffectLineGesture.Line(startX / width, startY / height, x / width, y / height))
            else -> box().let { (l, t, r, b) -> onGesture(EffectLineGesture.Ellipse((l + r) / 2f / width, (t + b) / 2f / height, (r - l) / 2f / width, (b - t) / 2f / height)) }
        }
        onChanged()
    }

    fun cancel() { dragging = false; onChanged() }

    /** Leaving the sub tool drops the unfinished curve. */
    fun reset() { curve.clear(); cancel() }

    /** The ellipse being dragged: from its centre or corner to corner, square under Aspect. */
    private fun box(): FloatArray {
        var dx = currentX - startX; var dy = currentY - startY
        if (aspect) { val side = max(abs(dx), abs(dy)); dx = if (dx < 0) -side else side; dy = if (dy < 0) -side else side }
        return if (fromCenter) floatArrayOf(startX - abs(dx), startY - abs(dy), startX + abs(dx), startY + abs(dy))
        else floatArrayOf(min(startX, startX + dx), min(startY, startY + dy), max(startX, startX + dx), max(startY, startY + dy))
    }

    fun draw(canvas: Canvas, scale: Float) {
        paint.strokeWidth = 1.5f * density / scale
        paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
        if (curve.isNotEmpty()) {
            path.reset(); path.moveTo(curve.first().first, curve.first().second)
            curve.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
            path.lineTo(currentX, currentY)
            canvas.drawPath(path, paint)
            curve.forEach { (px, py) -> val r = 3f * density / scale; canvas.drawRect(px - r, py - r, px + r, py + r, paint) }
        }
        val tool = tool
        if (dragging && tool != null && !tool.curvedReference && !spline) {
            if (tool.kind == EffectLineKind.SPEED) canvas.drawLine(startX, startY, currentX, currentY, paint)
            else box().let { (l, t, r, b) -> canvas.drawOval(l, t, r, b, paint) }
        }
        paint.pathEffect = null
    }

    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xE02F80ED.toInt() }

    private companion object {
        const val CLOSE_DP = 16f
    }
}
