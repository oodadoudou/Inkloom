package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.inkloom.document.SpecialCurveRulers
import app.inkloom.document.SpecialRuler
import app.inkloom.document.SpecialRulerHandle
import app.inkloom.document.SpecialRulerMode
import app.inkloom.document.SpecialRulerState
import app.inkloom.document.SpecialRulerTransforms
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The special rulers shown on the canvas, from every layer whose rulers cover the active layer.
 * The snapping one is drawn blue, the others green as in CSP; the active layer's own rulers can be
 * moved, turned and scaled while the ruler tool edits. Coordinates are view pixels and
 * visible-page fractions; [unit] is view pixels per page pixel.
 */
internal class LayerSpecialRulerCanvas(private val density: Float) {
    /** (owner layer, ruler) pairs in visible-page fractions. */
    var rulers: List<Pair<String, SpecialRuler>> = emptyList()
    var activeLayerId: String = ""
    /** The ruler tool is editing rulers. */
    var editing = false

    private var dragId: String? = null
    private var dragHandle: SpecialRulerHandle? = null
    private var preview: SpecialRulerState? = null

    val isDragging: Boolean get() = dragId != null

    /** The snapping special ruler, as the stroke constraint sees it. */
    fun snapping(snapToRulers: Boolean): SpecialRulerState =
        rulers.firstOrNull { it.second.snap }?.second?.state(assisted = snapToRulers) ?: SpecialRulerState()

    private fun own() = rulers.filter { it.first == activeLayerId }.map { it.second }

    fun down(x: Float, y: Float, width: Float, height: Float, unit: Float, scale: Float): Boolean {
        if (!editing) return false
        val radius = TOUCH_DP * density / scale
        for (ruler in own().asReversed()) {
            val state = ruler.state(editing = true)
            val handle = SpecialRulerTransforms.hit(state, x, y, width, height, unit, radius, ROTATION_DP * density / scale) ?: continue
            dragId = ruler.id; dragHandle = handle; preview = state
            return true
        }
        return false
    }

    fun move(x: Float, y: Float, width: Float, height: Float, unit: Float) {
        val handle = dragHandle ?: return
        preview = preview?.let { SpecialRulerTransforms.move(it, handle, x, y, width, height, unit) }
    }

    /** Ends a drag; returns the moved ruler (visible-page fractions) to save. */
    fun up(): SpecialRuler? {
        val id = dragId ?: return null
        val state = preview
        cancel()
        val ruler = own().firstOrNull { it.id == id } ?: return null
        return state?.let(ruler::placed)?.takeIf { it != ruler }
    }

    fun cancel() { dragId = null; dragHandle = null; preview = null }

    fun draw(canvas: Canvas, width: Float, height: Float, unit: Float, scale: Float) {
        if (width <= 0f || height <= 0f) return
        guidePaint.strokeWidth = 1.5f / scale
        handlePaint.strokeWidth = 1.5f / scale
        rulers.forEach { (owner, ruler) ->
            val ownEditable = editing && owner == activeLayerId
            val state = (if (ruler.id == dragId) preview else null) ?: ruler.state(editing = ownEditable)
            guidePaint.color = if (ruler.snap) SNAPPING else NOT_SNAPPING
            guidePaint.alpha = 140
            drawRuler(canvas, state, width, height, (state.spacing * unit).coerceAtLeast(8f), scale)
            if (ownEditable) drawHandles(canvas, state, width, height, unit, scale)
        }
    }

    private fun drawRuler(canvas: Canvas, state: SpecialRulerState, width: Float, height: Float, spacingPx: Float, scale: Float) {
        val centerX = state.centerX * width; val centerY = state.centerY * height
        val reach = hypot(width, height) * 1.6f
        when (state.mode) {
            SpecialRulerMode.NONE -> Unit
            SpecialRulerMode.PARALLEL_CURVE, SpecialRulerMode.MULTIPLE_CURVE, SpecialRulerMode.RADIAL_CURVE ->
                drawSpecialCurveRuler(canvas, state.copy(editing = false), width, height, spacingPx, guidePaint, fillPaint, HANDLE_DP * density / scale)
            SpecialRulerMode.PARALLEL -> parallel(canvas, centerX, centerY, state.angleDegrees, spacingPx, reach)
            SpecialRulerMode.RADIAL -> repeat(24) { index ->
                val radians = Math.toRadians(state.angleDegrees + index * 15.0)
                val dx = cos(radians).toFloat() * reach; val dy = sin(radians).toFloat() * reach
                canvas.drawLine(centerX - dx, centerY - dy, centerX + dx, centerY + dy, guidePaint)
            }
            SpecialRulerMode.CONCENTRIC -> {
                val checkpoint = canvas.save()
                canvas.rotate(state.angleDegrees, centerX, centerY)
                var radius = spacingPx
                val aspect = state.aspect
                while (radius * minOf(1f, aspect) <= reach) {
                    canvas.drawOval(centerX - radius * aspect, centerY - radius, centerX + radius * aspect, centerY + radius, guidePaint); radius += spacingPx
                }
                canvas.restoreToCount(checkpoint)
            }
            SpecialRulerMode.ISOMETRIC -> listOf(30f, 90f, 150f).forEach { parallel(canvas, centerX, centerY, state.angleDegrees + it, spacingPx, reach) }
        }
    }

    private fun parallel(canvas: Canvas, centerX: Float, centerY: Float, angleDegrees: Float, spacingPx: Float, reach: Float) {
        val checkpoint = canvas.save()
        canvas.rotate(angleDegrees, centerX, centerY)
        var offset = -reach
        while (offset <= reach) { canvas.drawLine(centerX - reach, centerY + offset, centerX + reach, centerY + offset, guidePaint); offset += spacingPx }
        canvas.restoreToCount(checkpoint)
    }

    private fun drawHandles(canvas: Canvas, state: SpecialRulerState, width: Float, height: Float, unit: Float, scale: Float) {
        val radius = HANDLE_DP * density / scale
        val cx = state.centerX * width; val cy = state.centerY * height
        handlePaint.color = guidePaint.color
        fun handle(x: Float, y: Float) { canvas.drawCircle(x, y, radius, fillPaint); canvas.drawCircle(x, y, radius, handlePaint) }
        if (state.mode in SpecialCurveRulers.CURVE_MODES) {
            canvas.drawPath(android.graphics.Path().apply {
                SpecialCurveRulers.reference(state.curve, width, height, state.curveKind).forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }
            }, handlePaint)
            state.curve.forEach { handle(it.x * width, it.y * height) }
        }
        // The centre: a cross in a circle, as CSP's "+".
        handle(cx, cy)
        canvas.drawLine(cx - radius * .6f, cy, cx + radius * .6f, cy, handlePaint)
        canvas.drawLine(cx, cy - radius * .6f, cx, cy + radius * .6f, handlePaint)
        if (SpecialRulerTransforms.canRotate(state.mode)) {
            val r = SpecialRulerTransforms.rotationHandle(state, width, height, ROTATION_DP * density / scale)
            canvas.drawLine(cx, cy, r.x, r.y, handlePaint); handle(r.x, r.y)
        }
        val s = SpecialRulerTransforms.scaleHandle(state, width, height, unit)
        canvas.drawRect(s.x - radius * .8f, s.y - radius * .8f, s.x + radius * .8f, s.y + radius * .8f, fillPaint)
        canvas.drawRect(s.x - radius * .8f, s.y - radius * .8f, s.x + radius * .8f, s.y + radius * .8f, handlePaint)
    }

    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }

    companion object {
        private val SNAPPING = Color.rgb(55, 116, 220)
        /** CSP draws special rulers that cannot snap in green. */
        private val NOT_SNAPPING = Color.rgb(60, 170, 90)
        const val TOUCH_DP = 28f
        const val HANDLE_DP = 8f
        const val ROTATION_DP = 72f
    }
}
