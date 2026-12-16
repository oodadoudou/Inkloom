package app.inkloom.ui

import app.inkloom.document.FigureBoxRule
import app.inkloom.document.FigureGeometry
import app.inkloom.document.FigureInputGeometry
import app.inkloom.document.FigureKind
import app.inkloom.settings.FigureAspect
import app.inkloom.settings.FigureLineFill
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.PolylineCurve
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Direct draw: turns shape-tool contacts into figure outlines in surface pixels. Lines,
 * rectangles, ellipses and polygons are dragged and finish on lift; with Adjust angle after fixed, a
 * second drag turns them first. A curve is dragged end to end, then a second contact bends it. A
 * polyline or spline takes one point per contact and ends on a double tap, or closes on a tap at its
 * first point. Lasso fill is drawn freehand and fills on lift.
 */
internal class FigureToolController {
    /** What the canvas paints after a contact event. */
    sealed interface Step {
        /** Show [outline] as a live preview. */
        class Preview(val outline: FloatArray) : Step
        /**
         * Paint [outline] and keep it. A figure placed point by point names those points, in order and
         * on the outline, as [anchors]; [cornered] when the outline runs straight between them.
         */
        class Commit(val outline: FloatArray, val anchors: FloatArray? = null, val cornered: Boolean = false) : Step
        /** Nothing on the page; any draft waits for the next contact. */
        data object Idle : Step
    }

    var kind = FigureKind.LINE
        set(value) { if (field != value) { field = value; reset() } }
    var sides = 5
        set(value) { field = value.coerceIn(3, 32) }
    var options = FigureOptions()
        set(value) { field = value.normalized() }

    /** Whether the finished figure is drawn as a brush line, filled in the main colour, or both. */
    val paintsLine: Boolean get() = kind != FigureKind.LASSO_FILL && (!kind.boxed || options.lineFill != FigureLineFill.FILL)
    val paintsFill: Boolean get() = kind == FigureKind.LASSO_FILL || (kind.boxed && options.lineFill != FigureLineFill.LINE)

    /** Placed points (polyline, spline, Bezier anchors) or the two ends of a curve being bent. */
    private val placed = ArrayList<Float>()
    /** Each Bezier anchor's outgoing handle, as dx, dy. */
    private val handles = ArrayList<Float>()
    /** The freehand outline of a lasso fill. */
    private val lasso = ArrayList<Float>()
    private var startX = 0f
    private var startY = 0f
    private var x = 0f
    private var y = 0f
    private var contact = false
    private var constrained = false
    private var lastTapMillis = Long.MIN_VALUE
    /** A figure waiting to be turned: its outline, its centre and the angle so far. */
    private var turning: FloatArray? = null
    private var turnCentreX = 0f
    private var turnCentreY = 0f
    private var turnAngle = 0f
    private var turnFrom = 0f

    /** True while a fixed figure waits for the drag that turns it. */
    val awaitingTurn: Boolean get() = turning != null && !contact

    /** The figure placed so far, shown between contacts; null when there is none. */
    val draft: FloatArray?
        get() = when {
            contact || placed.size < 4 -> null
            kind == FigureKind.CURVE -> placed.toFloatArray()
            draggedBezier -> FigureGeometry.bezier(placed.toFloatArray(), handles.toFloatArray(), closed = false)
            else -> joined(placed.toFloatArray(), closed = false)
        }

    /** A Bezier curve whose handles are pulled out by dragging (How to specify: By drag). */
    private val draggedBezier: Boolean get() = kind == FigureKind.BEZIER && options.bezierByDrag

    /** Continuous curve's Curve for the point-by-point figures: the sub tool's, or Quadratic Bezier on a polyline. */
    private val curve: PolylineCurve get() = when (kind) {
        FigureKind.SPLINE -> PolylineCurve.SPLINE
        FigureKind.BEZIER -> PolylineCurve.CUBIC
        else -> if (options.curve == PolylineCurve.QUADRATIC) PolylineCurve.QUADRATIC else PolylineCurve.STRAIGHT
    }

    private fun joined(points: FloatArray, closed: Boolean) = FigureInputGeometry.joined(points, curve, closed)

    /** Points placed so far, as x, y pairs. */
    val draftPoints: FloatArray get() = placed.toFloatArray()

    /** Each placed Bezier anchor's outgoing handle (dx, dy), in [draftPoints] order. */
    val draftHandles: FloatArray get() = handles.toFloatArray()

    /** A placed Bezier point being dragged: its anchor index, and whether it is the anchor (0), its handle (1) or its mirrored handle (-1). */
    private var editAnchor = -1
    private var editPart = 0
    private var editFromX = 0f
    private var editFromY = 0f

    /** [pickRadius]: how near a placed Bezier anchor or handle end a contact must start to drag it, in surface pixels. */
    fun down(x: Float, y: Float, pickRadius: Float = 0f) {
        contact = true
        startX = x; startY = y; this.x = x; this.y = y
        editAnchor = -1
        if (draggedBezier && pickRadius > 0f) pickBezierPoint(x, y, pickRadius)
        if (turning != null) turnFrom = atan2(y - turnCentreY, x - turnCentreX) - turnAngle
        if (kind == FigureKind.LASSO_FILL) { lasso.clear(); lasso += x; lasso += y }
    }

    /** [constrain] is Shift: square box, circle, or a line at 45° steps. */
    fun move(x: Float, y: Float, constrain: Boolean = false): Step {
        if (!contact) return Step.Idle
        this.x = x; this.y = y; constrained = constrain
        snapToAngle()
        if (editAnchor >= 0) { dragBezierPoint(); return if (placed.size >= 4) Step.Preview(requireNotNull(draft())) else Step.Idle }
        if (kind == FigureKind.LASSO_FILL && hypot(x - lasso[lasso.size - 2], y - lasso[lasso.size - 1]) >= LASSO_STEP) { lasso += x; lasso += y }
        return outline()?.let(Step::Preview) ?: Step.Idle
    }

    /** Continuous curve's Snap angle: the pen turns about the line's start or the last placed point in steps. */
    private fun snapToAngle() {
        if (!options.lineSnap || turning != null || editAnchor >= 0 || constrained) return
        val (fromX, fromY) = when {
            kind == FigureKind.LINE -> startX to startY
            kind.pointByPoint && !draggedBezier && placed.size >= 2 -> placed[placed.size - 2] to placed[placed.size - 1]
            else -> return
        }
        val (sx, sy) = FigureInputGeometry.lineEnd(fromX, fromY, x, y, options)
        x = sx; y = sy
    }

    /** Ends the contact; [tapRadius] is how far a tap may wander, in surface pixels. */
    fun up(x: Float, y: Float, timeMillis: Long, tapRadius: Float, constrain: Boolean = false): Step {
        if (!contact) return Step.Idle
        move(x, y, constrain)
        contact = false
        val tap = hypot(x - startX, y - startY) <= tapRadius
        turning?.let { base -> return finishTurn(base) }
        // A placed point was dragged: the curve is reshaped and waits for more points.
        if (editAnchor >= 0) {
            if (!tap) { editAnchor = -1; return Step.Idle }
            restoreBezierPoint()
            editAnchor = -1
        }
        return when {
            kind == FigureKind.CURVE -> curveUp(tap)
            kind.pointByPoint -> pointUp(tap, timeMillis, tapRadius)
            kind == FigureKind.LASSO_FILL -> lassoUp()
            tap -> Step.Idle
            else -> outline()?.let { outline -> if (options.adjustAngle && turnable()) startTurn(outline) else Step.Commit(outline) } ?: Step.Idle
        }
    }

    /** The contact was cancelled: nothing is painted and the draft stays. */
    fun cancelContact() {
        if (editAnchor >= 0) restoreBezierPoint()
        editAnchor = -1
        contact = false
    }

    private fun draft(): FloatArray? = if (placed.size < 4) null else FigureGeometry.bezier(placed.toFloatArray(), handles.toFloatArray(), closed = false)

    /** Bezier editing while drawing: a handle end moves the handle (its mirror follows), an anchor moves with its handles. */
    private fun pickBezierPoint(x: Float, y: Float, radius: Float) {
        // Handle ends win over anchors, so a short handle can still be caught.
        fun nearest(parts: List<Int>): Pair<Int, Int>? {
            var best: Pair<Int, Int>? = null
            var bestDistance = radius
            for (i in 0 until placed.size / 2) for (part in parts) {
                val hx = handles[i * 2] * part; val hy = handles[i * 2 + 1] * part
                if (part != 0 && hx == 0f && hy == 0f) continue
                val d = hypot(x - placed[i * 2] - hx, y - placed[i * 2 + 1] - hy)
                if (d <= bestDistance) { bestDistance = d; best = i to part }
            }
            return best
        }
        val (anchor, part) = nearest(listOf(1, -1)) ?: nearest(listOf(0)) ?: return
        editAnchor = anchor; editPart = part
        editFromX = if (part == 0) placed[anchor * 2] else handles[anchor * 2]
        editFromY = if (part == 0) placed[anchor * 2 + 1] else handles[anchor * 2 + 1]
    }

    private fun dragBezierPoint() {
        val i = editAnchor
        if (editPart == 0) { placed[i * 2] = editFromX + x - startX; placed[i * 2 + 1] = editFromY + y - startY }
        else {
            val hx = x - placed[i * 2]; val hy = y - placed[i * 2 + 1]
            handles[i * 2] = hx * editPart; handles[i * 2 + 1] = hy * editPart
        }
    }

    private fun restoreBezierPoint() {
        val i = editAnchor
        if (editPart == 0) { placed[i * 2] = editFromX; placed[i * 2 + 1] = editFromY }
        else { handles[i * 2] = editFromX; handles[i * 2 + 1] = editFromY }
    }

    /** Forgets the contact and the draft. */
    fun reset() {
        placed.clear(); handles.clear(); lasso.clear(); contact = false; lastTapMillis = Long.MIN_VALUE; turning = null; turnAngle = 0f
    }

    private fun turnable() = kind.boxed || kind == FigureKind.LINE

    private fun startTurn(outline: FloatArray): Step {
        turning = outline
        val (cx, cy) = FigureGeometry.centre(outline)
        turnCentreX = cx; turnCentreY = cy; turnAngle = 0f
        return Step.Preview(outline)
    }

    /** A drag has turned the figure, or a tap keeps its angle: either way it is fixed now. */
    private fun finishTurn(base: FloatArray): Step {
        val outline = FigureGeometry.rotated(base, turnCentreX, turnCentreY, turnAngle)
        reset()
        return Step.Commit(outline)
    }

    private fun lassoUp(): Step {
        val outline = if (lasso.size >= 6) (lasso + listOf(lasso[0], lasso[1])).toFloatArray() else null
        lasso.clear()
        return outline?.let(Step::Commit) ?: Step.Idle
    }

    private fun curveUp(tap: Boolean): Step {
        if (placed.size == 4) {
            val outline = outline()
            placed.clear()
            return outline?.let(Step::Commit) ?: Step.Idle
        }
        if (!tap) { placed += startX; placed += startY; placed += x; placed += y }
        return Step.Idle
    }

    private fun pointUp(tap: Boolean, timeMillis: Long, tapRadius: Float): Step {
        val count = placed.size / 2
        val near = tapRadius * 2f
        // A Bezier anchor sits where the contact began; the drag only pulled out its handle.
        val bezier = draggedBezier
        val px = if (bezier) startX else x
        val py = if (bezier) startY else y
        val closes = count >= 3 && (!bezier || tap) && hypot(px - placed[0], py - placed[1]) <= near
        val doubleTap = tap && count >= 1 && ActiveCanvasPreferences.value.tool.figureDoubleTapConfirm && timeMillis - lastTapMillis <= DOUBLE_TAP_MS &&
            hypot(x - placed[placed.size - 2], y - placed[placed.size - 1]) <= near
        lastTapMillis = if (tap) timeMillis else Long.MIN_VALUE
        val edited = if (tap && !closes && !doubleTap && options.addDeletePoints && kind != FigureKind.BEZIER)
            FigureInputGeometry.addOrDelete(placed.toFloatArray(), px, py, near) else null
        return when {
            closes -> finish(closed = true)
            doubleTap -> if (count >= 2) finish(closed = options.closeLine && count >= 3) else { reset(); Step.Idle }
            edited != null -> { placed.clear(); edited.toCollection(placed); lastTapMillis = Long.MIN_VALUE; Step.Idle }
            else -> {
                placed += px; placed += py
                if (bezier) { handles += if (tap) 0f else x - startX; handles += if (tap) 0f else y - startY }
                Step.Idle
            }
        }
    }

    /** Ends a point-by-point figure as it stands (Enter); null when it has too few points. */
    fun finishDraft(): Step? = if (kind.pointByPoint && placed.size >= 4 && !contact) finish(closed = options.closeLine && placed.size >= 6) else null

    private fun finish(closed: Boolean): Step {
        val outline = if (draggedBezier) FigureGeometry.bezier(placed.toFloatArray(), handles.toFloatArray(), closed)
            else joined(placed.toFloatArray(), closed)
        // A closed figure ends where it began.
        val anchors = if (closed) (placed + listOf(placed[0], placed[1])).toFloatArray() else placed.toFloatArray()
        val cornered = curve == PolylineCurve.STRAIGHT
        reset()
        return Step.Commit(outline, anchors, cornered)
    }

    private fun boxRule() = FigureBoxRule(
        fromCenter = options.startFromCenter,
        ratio = (options.aspectWidth / options.aspectHeight).takeIf { options.aspect == FigureAspect.RATIO },
        size = (options.aspectWidth to options.aspectHeight).takeIf { options.aspect == FigureAspect.SIZE },
        square = constrained,
    )

    /** The figure with the contact where it is now, or null while it is too small to show. */
    private fun outline(): FloatArray? {
        turning?.let { base ->
            turnAngle = FigureGeometry.snapAngle(atan2(y - turnCentreY, x - turnCentreX) - turnFrom, options.snapAngleDegrees)
            return FigureGeometry.rotated(base, turnCentreX, turnCentreY, turnAngle)
        }
        return when {
            kind == FigureKind.LASSO_FILL -> if (lasso.size < 6) null else lasso.toFloatArray()
            kind == FigureKind.CURVE && placed.size == 4 -> FigureGeometry.curve(placed[0], placed[1], placed[2], placed[3], x, y)
            kind == FigureKind.CURVE -> if (hypot(x - startX, y - startY) < 1f) null else floatArrayOf(startX, startY, x, y)
            // Show line preview off: only what is placed shows until the new point is.
            draggedBezier -> if (placed.isEmpty()) null else if (!options.linePreview) draft()
                else FigureGeometry.bezier((placed + listOf(startX, startY)).toFloatArray(), (handles + listOf(x - startX, y - startY)).toFloatArray(), closed = false)
            kind.pointByPoint -> if (placed.isEmpty()) null
                else joined((placed + listOf(x, y)).toFloatArray(), closed = false)
            kind == FigureKind.LINE -> if (hypot(x - startX, y - startY) < 1f) null
                else if (constrained) FigureGeometry.snappedLine(startX, startY, x, y) else floatArrayOf(startX, startY, x, y)
            else -> {
                val box = FigureGeometry.box(startX, startY, x, y, boxRule())
                if (kotlin.math.abs(box[2] - box[0]) < 1f || kotlin.math.abs(box[3] - box[1]) < 1f) null
                else if (!kind.cornered) FigureGeometry.dragged(kind, box[0], box[1], box[2], box[3], sides)
                else if (options.cornerByLength) FigureGeometry.dragged(kind, box[0], box[1], box[2], box[3], sides, cornerLength = options.cornerLength)
                else FigureGeometry.dragged(kind, box[0], box[1], box[2], box[3], sides, options.cornerRoundness)
            }
        }
    }

    private companion object {
        const val DOUBLE_TAP_MS = 350L
        /** Lasso points closer than this, in surface pixels, are skipped. */
        const val LASSO_STEP = 1.5f
    }
}
