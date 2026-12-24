package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.ApplicableRuler
import app.inkloom.document.FigureInputGeometry
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.figureInput
import app.inkloom.document.LayerRulers
import app.inkloom.document.PageCrop
import app.inkloom.document.PageCropTransform
import app.inkloom.document.RulerGeometry
import app.inkloom.document.RulerPathKind
import app.inkloom.document.RulerShape
import app.inkloom.document.RulerToolMode
import kotlin.math.abs
import kotlin.math.hypot

/** Rulers are kept in whole-page fractions; the canvas works in the visible (cropped) page. */
internal object RulerCrop {
    fun project(rulers: LayerRulers, crop: PageCrop): LayerRulers {
        val c = PageCropTransform.normalized(crop)
        if (c == PageCrop()) return rulers
        return RulerGeometry.mapped(rulers, { x, y -> (x - c.left) / (c.right - c.left) to (y - c.top) / (c.bottom - c.top) },
            sourceAspect = 1f, targetAspect = (c.right - c.left) / (c.bottom - c.top))
    }

    fun unproject(rulers: LayerRulers, crop: PageCrop): LayerRulers {
        val c = PageCropTransform.normalized(crop)
        if (c == PageCrop()) return rulers
        return RulerGeometry.mapped(rulers, { x, y -> c.left + x * (c.right - c.left) to c.top + y * (c.bottom - c.top) },
            sourceAspect = (c.right - c.left) / (c.bottom - c.top), targetAspect = 1f)
    }
}

/**
 * The ruler tool on the canvas: creates rulers on the active layer and edits them. Coordinates are
 * view pixels; [scale] is the viewport zoom, so hit distances stay the same on screen.
 */
internal class RulerToolController(private val density: Float) {
    var mode = RulerToolMode.STRAIGHT
    var polygonSides = 6
    var perspectiveProcess = app.inkloom.document.PerspectiveProcess.ADD_VANISHING_POINT
    /** The page's width in pixels, for Aspect type's sizes. */
    var pageWidth = 1f
    /** Add vanishing point: the first of the two guides, waiting for the second (x1, y1, x2, y2 page fractions). */
    private var pendingGuide: FloatArray? = null
    /** The active layer's rulers in visible-page fractions. */
    var rulers: LayerRulers? = null
    var selectedId: String? = null
        private set
    var onCommit: (LayerRulers) -> Unit = {}
    /** Create at editing layer off: the new ruler goes on a layer of its own. */
    var onCommitNewLayer: (LayerRulers) -> Unit = {}
    /** The Symmetrical ruler sub tool placed the symmetry ruler. */
    var onSymmetry: (app.inkloom.document.SymmetryGuideState) -> Unit = {}
    var onChanged: () -> Unit = {}
    /** The page's resolution, for scales in length units. */
    var pageDpi = 300f
    private val turn = RulerTurn()
    /** A concentric circle ruler waiting for Adjust angle after fixed. */
    private var turningSpecial: app.inkloom.document.SpecialRuler? = null
    private var drawUnit = 1f

    private val draft = mutableListOf<Float>()
    /** The ruler pen's Stabilization and Post correction. */
    private val pen = PenStrokeInput(app.inkloom.settings.StrokeInputTool.RULER_PEN)
    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragX = 0f
    private var dragY = 0f
    private var dragging = false
    private var editPoint = -1
    private var editOriginal: RulerShape? = null
    private var editVanishingPoint = -1
    private var editPerspective: app.inkloom.document.PerspectiveRuler? = null
    private var editLensCenter = false
    private var lastTapTime = 0L

    fun down(x: Float, y: Float, width: Float, height: Float, scale: Float) {
        dragStartX = x; dragStartY = y; dragX = x; dragY = y; dragging = true
        if (turn.shape != null) { turn.press(x, y, width, height); onChanged(); return }
        if (mode != RulerToolMode.EDIT) {
            if (mode == RulerToolMode.PEN) { draft.clear(); draft += x; draft += y; pen.begin(scale, scale); pen.steady(x, y) }
            onChanged(); return
        }
        val shapes = rulers?.shapes.orEmpty()
        val radius = HANDLE_DP * density / scale
        rulers?.perspective?.let { perspective ->
            val index = (0 until perspective.count).firstOrNull { hypot(perspective.x(it) * width - x, perspective.y(it) * height - y) <= radius }
            if (index != null && !perspective.fixed[index]) { editVanishingPoint = index; editPerspective = perspective; selectedId = null; onChanged(); return }
            if (perspective.isFisheye && hypot(perspective.centerX * width - x, perspective.centerY * height - y) <= radius) {
                editLensCenter = true; editPerspective = perspective; selectedId = null; onChanged(); return
            }
        }
        // Control points first, then the line itself.
        for (shape in shapes.asReversed()) {
            val index = handles(shape, width, height).withIndex().firstOrNull { (_, p) -> hypot(p.first - x, p.second - y) <= radius }?.index
            if (index != null) { select(shape, index); return }
        }
        val hit = shapes.asReversed().firstOrNull { RulerGeometry.distance(it, x, y, width, height) <= LINE_DP * density / scale }
        if (hit != null) select(hit, -1) else { selectedId = null; editOriginal = null; dragging = false; onChanged() }
    }

    fun move(x: Float, y: Float, width: Float, height: Float) {
        if (!dragging) return
        dragX = x; dragY = y
        if (turn.shape != null) { turn.drag(x, y, width, height, if (turningSpecial == null) figureInput.snapAngleDegrees else RulerCreation.extras.let { if (it.specialSnapAngle) it.specialAngleStep else 0f }); onChanged(); return }
        snapToAngle()
        if (mode == RulerToolMode.PEN) pen.steady(x, y).let { (px, py) -> draft += px; draft += py }
        if (mode == RulerToolMode.EDIT) editOriginal?.let { original -> replace(edited(original, width, height)) }
        if (mode == RulerToolMode.EDIT) editPerspective?.let { original ->
            val dx = (x - dragStartX) / width; val dy = (y - dragStartY) / height
            rulers = rulers?.copy(perspective = if (editLensCenter) original.movedCenter(original.centerX + dx, original.centerY + dy)
                else original.moved(editVanishingPoint, original.x(editVanishingPoint) + dx, original.y(editVanishingPoint) + dy))
        }
        onChanged()
    }

    fun up(x: Float, y: Float, width: Float, height: Float, scale: Float, timeMillis: Long) {
        if (!dragging) return
        move(x, y, width, height)
        dragging = false
        val tap = hypot(x - dragStartX, y - dragStartY) < dragStartSlopPx() / scale
        if (turn.shape != null) { if (tap) turn.current(width, height)?.let { val degrees = turn.degrees; turn.clear(); turningSpecial?.let { s -> turningSpecial = null; addSpecial(s.copy(angleDegrees = degrees).let { r -> r.placed(r.state()) }) } ?: add(it) }; onChanged(); return }
        when (mode) {
            RulerToolMode.EDIT -> {
                editOriginal?.let { original ->
                    val shape = rulers?.shapes?.firstOrNull { it.id == original.id }
                    if (shape != null && shape != original) rulers?.let(onCommit)
                    editOriginal = null
                }
                editPerspective?.let { original ->
                    if (rulers?.perspective != original) rulers?.let(onCommit)
                    editPerspective = null; editVanishingPoint = -1; editLensCenter = false
                }
            }
            RulerToolMode.STRAIGHT -> if (!tap) add(RulerShape.Straight(x1 = dragStartX / width, y1 = dragStartY / height, x2 = dragX / width, y2 = dragY / height))
            RulerToolMode.RECTANGLE, RulerToolMode.ELLIPSE, RulerToolMode.POLYGON -> if (!tap) figureRuler(width, height).let { if (figureInput.adjustAngle) turn.begin(it) else add(it) }
            RulerToolMode.SPECIAL -> if (tap && RulerCreation.placesCurve(RulerCreation.extras)) tapDraft(x, y, width, height, scale, timeMillis)
            else if (!tap && draft.isEmpty()) RulerCreation.extras.let { e ->
                when (val made = RulerCreation.special(e.special, dragStartX / width, dragStartY / height, x / width, y / height, width, height,
                    e.specialAngleStep.takeIf { e.specialSnapAngle })) {
                    is app.inkloom.document.SpecialRuler -> if (made.mode == app.inkloom.document.SpecialRulerMode.CONCENTRIC && e.concentricAdjustAngle) {
                        turningSpecial = made; turn.begin(RulerCreation.concentricOutline(made, x / width, y / height, width, height))
                    } else addSpecial(made)
                    is RulerShape -> add(made)
                }
            }
            RulerToolMode.SYMMETRY -> if (!tap) {
                // Create at editing layer off: the symmetrical ruler comes with a new layer of its own.
                if (!RulerCreation.extras.createsAtEditingLayer(mode.name)) onCommitNewLayer(LayerRulers())
                onSymmetry(RulerCreation.symmetry(dragStartX / width, dragStartY / height, x / width, y / height, width, height, RulerCreation.extras))
            }
            RulerToolMode.PEN -> {
                val simplified = RulerGeometry.simplify(pen.corrected(draft.toFloatArray()), PEN_TOLERANCE_PX)
                draft.clear()
                if (!tap && simplified.size >= 4) add(RulerShape.Path(points = simplified.mapIndexed { i, v -> v / if (i % 2 == 0) width else height },
                    kind = RulerPathKind.PEN))
            }
            RulerToolMode.PERSPECTIVE -> perspectiveUp(x, y, width, height, scale, tap)
            RulerToolMode.GUIDE -> if (!tap) {
                // As with the guide tool, the drag direction decides the guide's direction.
                val vertical = abs(y - dragStartY) > abs(x - dragStartX)
                add(RulerShape.Guide(vertical = vertical, position = if (vertical) x / width else y / height))
            }
            RulerToolMode.CURVE, RulerToolMode.POLYLINE -> if (tap) tapDraft(x, y, width, height, scale, timeMillis)
        }
        onChanged()
    }

    /** A tap of the curve, polyline or special curve ruler: places a point, or closes or finishes the line. */
    private fun tapDraft(x: Float, y: Float, width: Float, height: Float, scale: Float, timeMillis: Long) {
        val near = TAP_DP * 2 * density / scale
        val closesShape = draft.size >= 6 && hypot(x - draft[0], y - draft[1]) <= near
        val doubleTap = draft.size >= 4 && ActiveCanvasPreferences.value.tool.figureDoubleTapConfirm && timeMillis - lastTapTime <= DOUBLE_TAP_MS &&
            hypot(x - draft[draft.size - 2], y - draft[draft.size - 1]) <= near
        lastTapTime = timeMillis
        // Add/delete control points while drawing: the special curve rulers' own setting, the curve and polyline rulers' Continuous curve.
        val addDelete = if (mode == RulerToolMode.SPECIAL) RulerCreation.extras.specialAddDeletePoints else figureInput.addDeletePoints
        val edited = if (!closesShape && !doubleTap && addDelete) app.inkloom.document.FigureInputGeometry.addOrDelete(draft.toFloatArray(), dragX, dragY, near) else null
        when {
            closesShape -> finish(width, height, closed = true)
            doubleTap -> finish(width, height, closed = figureInput.closeLine && draft.size >= 6)
            edited != null -> { draft.clear(); edited.forEach { draft += it }; lastTapTime = 0L }
            else -> { draft += dragX; draft += dragY }
        }
    }

    fun cancel() {
        if (mode == RulerToolMode.EDIT) editOriginal?.let { replace(it) }
        if (mode == RulerToolMode.EDIT) editPerspective?.let { rulers = rulers?.copy(perspective = it) }
        editOriginal = null; editPerspective = null; editLensCenter = false; dragging = false
        if (mode == RulerToolMode.PEN) draft.clear()
        turn.clear(); turningSpecial = null
        onChanged()
    }

    /** Ends a curve or polyline that is being placed point by point. */
    fun finishDraft(width: Float, height: Float): Boolean = finish(width, height, closed = figureInput.closeLine && draft.size >= 6)

    private val figureInput get() = ActiveCanvasPreferences.value.figureInput(FigureInputTool.RULER)

    /** Continuous curve's Snap angle: a straight ruler turns about its start, a polyline's next point about the last. */
    private fun snapToAngle() {
        val (fromX, fromY) = when {
            mode == RulerToolMode.STRAIGHT -> dragStartX to dragStartY
            (mode == RulerToolMode.POLYLINE || mode == RulerToolMode.CURVE) && draft.size >= 2 -> draft[draft.size - 2] to draft[draft.size - 1]
            else -> return
        }
        val (x, y) = FigureInputGeometry.lineEnd(fromX, fromY, dragX, dragY, figureInput)
        dragX = x; dragY = y
    }

    /** A figure ruler dragged out under Start from center and Aspect type. */
    private fun figureRuler(width: Float, height: Float): RulerShape.Path {
        val unit = width / pageWidth.coerceAtLeast(1f)
        val b = FigureInputGeometry.box(dragStartX, dragStartY, dragX, dragY, figureInput, unit, unit)
        return RulerCreation.rounded(RulerGeometry.figure(RulerPathKind.valueOf(mode.name), b[0] / width, b[1] / height, b[2] / width, b[3] / height,
            width, height, polygonSides), figureInput, width, height)
    }

    fun cancelDraft() { draft.clear(); pendingGuide = null; turn.clear(); turningSpecial = null; onChanged() }

    /** The Perspective ruler sub tool: drags draw guides, taps pick a vanishing point or guide. */
    private fun perspectiveUp(x: Float, y: Float, width: Float, height: Float, scale: Float, tap: Boolean) {
        val current = rulers ?: LayerRulers()
        val perspective = current.perspective
        val line = floatArrayOf(dragStartX / width, dragStartY / height, x / width, y / height)
        val next: app.inkloom.document.PerspectiveRuler? = when (perspectiveProcess) {
            app.inkloom.document.PerspectiveProcess.ADD_VANISHING_POINT -> {
                if (tap) return
                val first = pendingGuide ?: run { pendingGuide = line; return }
                pendingGuide = null
                app.inkloom.document.PerspectiveRulerEdits.addVanishingPoint(perspective, first, line, width, height)
            }
            app.inkloom.document.PerspectiveProcess.ADD_GUIDE -> if (tap || perspective == null) return
                else app.inkloom.document.PerspectiveRulerEdits.addGuide(perspective, line[0], line[1], line[2], line[3], width, height)
            else -> {
                if (!tap || perspective == null) return
                val hit = app.inkloom.document.PerspectiveRulerEdits.hit(perspective, x, y, width, height, HANDLE_DP * density / scale) ?: return
                when (perspectiveProcess) {
                    app.inkloom.document.PerspectiveProcess.DELETE_VANISHING_POINT -> app.inkloom.document.PerspectiveRulerEdits.deleteVanishingPoint(perspective, hit.point)
                    app.inkloom.document.PerspectiveProcess.DELETE_GUIDE -> if (hit.guide < 0) return
                        else app.inkloom.document.PerspectiveRulerEdits.deleteGuide(perspective, hit.point, hit.guide)
                    app.inkloom.document.PerspectiveProcess.FIX_VANISHING_POINT -> app.inkloom.document.PerspectiveRulerEdits.toggleFixed(perspective, hit.point)
                    else -> app.inkloom.document.PerspectiveRulerEdits.infinitize(perspective, hit.point, width, height)
                }
            }
        }
        if (next == perspective) return
        // Create at editing layer off: a new perspective ruler goes on a layer of its own.
        if (perspective == null && next != null && !RulerCreation.extras.createsAtEditingLayer(mode.name)) { onCommitNewLayer(LayerRulers(perspective = next)); return }
        val updated = current.copy(perspective = next, visible = true)
        rulers = updated
        onCommit(updated)
    }

    fun deleteSelected(): Boolean {
        val id = selectedId ?: return false
        val current = rulers ?: return false
        selectedId = null
        onCommit(current.copy(shapes = current.shapes.filterNot { it.id == id }))
        return true
    }

    fun draw(canvas: Canvas, width: Float, height: Float, scale: Float, others: List<ApplicableRuler>, activeLayerId: String, toolActive: Boolean,
             perspective: app.inkloom.document.PerspectiveRuler?) {
        val stroke = 1.5f * density / scale
        drawUnit = density / scale
        paint.strokeWidth = stroke
        val ownPerspective = rulers?.takeIf { toolActive && it.visible }?.perspective
        (ownPerspective ?: perspective)?.let { drawPerspective(canvas, it, width, height, scale,
            editable = ownPerspective != null && (mode == RulerToolMode.EDIT || mode == RulerToolMode.PERSPECTIVE)) }
        paint.strokeWidth = stroke
        others.filter { it.ownerId != activeLayerId || !toolActive }.forEach { ruler ->
            paint.color = if (ruler.ownerId == activeLayerId) RULER_COLOR else OTHER_LAYER_COLOR
            drawShape(canvas, ruler.shape, width, height)
        }
        if (!toolActive) return
        rulers?.takeIf { it.visible }?.shapes?.forEach { shape ->
            paint.color = RULER_COLOR
            paint.strokeWidth = if (shape.id == selectedId) stroke * 2f else stroke
            drawShape(canvas, shape, width, height)
            if (mode == RulerToolMode.EDIT) handles(shape, width, height).forEach { (x, y) ->
                canvas.drawCircle(x, y, 4f * density / scale, handleFill)
                canvas.drawCircle(x, y, 4f * density / scale, paint)
            }
        }
        paint.strokeWidth = stroke
        paint.color = RULER_COLOR
        draftShape(width, height)?.let { shape ->
            paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
            drawShape(canvas, shape, width, height)
            paint.pathEffect = null
        }
        if (mode == RulerToolMode.PERSPECTIVE) pendingGuide?.let { g ->
            paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
            canvas.drawLine(g[0] * width, g[1] * height, g[2] * width, g[3] * height, paint)
            paint.pathEffect = null
        }
        if (mode == RulerToolMode.CURVE || mode == RulerToolMode.POLYLINE) for (i in 0 until draft.size / 2)
            canvas.drawCircle(draft[i * 2], draft[i * 2 + 1], 3.5f * density / scale, handleFill)
    }

    /** Eye level, guide lines towards each vanishing point, the optional ground grid and the point markers. */
    private fun drawPerspective(canvas: Canvas, ruler: app.inkloom.document.PerspectiveRuler, width: Float, height: Float, scale: Float, editable: Boolean) {
        paint.color = PERSPECTIVE_COLOR
        paint.strokeWidth = 1f * density / scale
        if (ruler.isFisheye) {
            drawFisheyeGuides(canvas, ruler, width, height, paint, path)
            if (editable) drawFisheyeCenter(canvas, ruler, width, height, 5f * density / scale, paint, handleFill)
            drawVanishingPoints(canvas, ruler, width, height, scale, editable)
            return
        }
        val reach = hypot(width, height) * 3f
        fun ray(x: Float, y: Float, tx: Float, ty: Float) {
            val dx = tx - x; val dy = ty - y; val length = hypot(dx, dy).coerceAtLeast(1e-3f)
            canvas.drawLine(x, y, x + dx / length * reach, y + dy / length * reach, paint)
        }
        val finite = (0 until ruler.count).filterNot(ruler::isInfinite)
        // Eye level: through the first two points, or level through a single point.
        if (finite.size >= 2 && finite[0] == 0 && finite[1] == 1) {
            val (ax, ay) = ruler.x(0) * width to ruler.y(0) * height; val (bx, by) = ruler.x(1) * width to ruler.y(1) * height
            ray(ax, ay, bx, by); ray(bx, by, ax, ay)
        } else finite.firstOrNull()?.let { canvas.drawLine(-reach, ruler.y(it) * height, reach, ruler.y(it) * height, paint) }
        // Each point's guides.
        for (i in 0 until ruler.count) for (g in 0 until ruler.guidesOf(i).size / 2) {
            val line = app.inkloom.document.PerspectiveRulerEdits.guideLine(ruler, i, g, width, height)
            canvas.drawLine(line[0], line[1], line[2], line[3], paint)
        }
        paint.alpha = 110
        for (index in 0 until ruler.count) {
            if (!ruler.snaps(index)) continue
            if (ruler.isInfinite(index)) {
                // Parallel lines across the page in the point's direction.
                val dx = ruler.x(index) * width; val dy = ruler.y(index) * height; val length = hypot(dx, dy).coerceAtLeast(1e-6f)
                val nx = -dy / length; val ny = dx / length
                for (k in -12..12) {
                    val ox = width / 2f + nx * k * hypot(width, height) / 24f; val oy = height / 2f + ny * k * hypot(width, height) / 24f
                    canvas.drawLine(ox - dx / length * reach, oy - dy / length * reach, ox + dx / length * reach, oy + dy / length * reach, paint)
                }
                continue
            }
            val x = ruler.x(index) * width; val y = ruler.y(index) * height
            // Guides fan out from the point across the page.
            for (k in 0..8) {
                val t = k / 8f
                ray(x, y, t * width, if (y < height / 2) height else 0f)
                ray(x, y, if (x < width / 2) width else 0f, t * height)
            }
        }
        ruler.planes.forEach { plane ->
            val lines = app.inkloom.document.PerspectiveRulerEdits.gridLines(ruler, plane, width, height)
            for (k in 0 until lines.size / 4) canvas.drawLine(lines[k * 4], lines[k * 4 + 1], lines[k * 4 + 2], lines[k * 4 + 3], paint)
        }
        paint.alpha = 255
        drawVanishingPoints(canvas, ruler, width, height, scale, editable)
    }

    private fun drawVanishingPoints(canvas: Canvas, ruler: app.inkloom.document.PerspectiveRuler, width: Float, height: Float, scale: Float, editable: Boolean) {
        val points = (0 until ruler.count).map { ruler.x(it) * width to ruler.y(it) * height }
        points.forEachIndexed { index, (x, y) ->
            if (ruler.isInfinite(index)) return@forEachIndexed
            val r = (if (editable) 6f else 4f) * density / scale
            if (ruler.snap[index]) canvas.drawCircle(x, y, r, handleFill)
            canvas.drawCircle(x, y, r, paint)
            if (ruler.fixed[index]) canvas.drawLine(x - r, y - r, x + r, y + r, paint)
        }
    }

    private fun drawShape(canvas: Canvas, shape: RulerShape, width: Float, height: Float) {
        val line = if (shape is RulerShape.Straight) {
            // Straight rulers snap along their whole line; draw it across the page.
            val dx = (shape.x2 - shape.x1) * width; val dy = (shape.y2 - shape.y1) * height
            val length = hypot(dx, dy).coerceAtLeast(1e-3f); val reach = hypot(width, height) * 2f
            floatArrayOf(shape.x1 * width - dx / length * reach, shape.y1 * height - dy / length * reach,
                shape.x1 * width + dx / length * reach, shape.y1 * height + dy / length * reach)
        } else RulerGeometry.polyline(shape, width, height)
        path.reset(); path.moveTo(line[0], line[1])
        for (i in 1 until line.size / 2) path.lineTo(line[i * 2], line[i * 2 + 1])
        canvas.drawPath(path, paint)
        RulerScaleDrawing.draw(canvas, shape, width, height, pageWidth, pageDpi, paint, drawUnit)
    }

    private fun draftShape(width: Float, height: Float): RulerShape? = turn.current(width, height) ?: when (mode) {
        RulerToolMode.STRAIGHT -> if (dragging && hypot(dragX - dragStartX, dragY - dragStartY) > 1f)
            RulerShape.Straight(x1 = dragStartX / width, y1 = dragStartY / height, x2 = dragX / width, y2 = dragY / height) else null
        RulerToolMode.RECTANGLE, RulerToolMode.ELLIPSE, RulerToolMode.POLYGON -> if (dragging && abs(dragX - dragStartX) > 1f && abs(dragY - dragStartY) > 1f)
            figureRuler(width, height) else null
        RulerToolMode.PEN -> if (draft.size >= 4) RulerShape.Path(points = draft.mapIndexed { i, v -> v / if (i % 2 == 0) width else height }) else null
        RulerToolMode.GUIDE -> if (dragging) {
            val vertical = abs(dragY - dragStartY) > abs(dragX - dragStartX)
            RulerShape.Guide(vertical = vertical, position = if (vertical) dragX / width else dragY / height)
        } else null
        RulerToolMode.CURVE, RulerToolMode.POLYLINE -> if (draft.size >= 4) RulerShape.Path(points = draft.mapIndexed { i, v -> v / if (i % 2 == 0) width else height },
            kind = pathKind()) else null
        RulerToolMode.SPECIAL -> if (draft.size >= 4) RulerShape.Path(points = draft.mapIndexed { i, v -> v / if (i % 2 == 0) width else height },
            kind = RulerCreation.extras.specialCurve.let { if (it == PolylineCurve.STRAIGHT) RulerPathKind.POLYLINE else RulerCreation.curveKind(it) })
            else if (dragging && hypot(dragX - dragStartX, dragY - dragStartY) > 1f) RulerShape.Straight(x1 = dragStartX / width, y1 = dragStartY / height, x2 = dragX / width, y2 = dragY / height) else null
        RulerToolMode.PERSPECTIVE, RulerToolMode.SYMMETRY -> if (dragging && hypot(dragX - dragStartX, dragY - dragStartY) > 1f && (mode != RulerToolMode.PERSPECTIVE ||
            perspectiveProcess in setOf(app.inkloom.document.PerspectiveProcess.ADD_VANISHING_POINT, app.inkloom.document.PerspectiveProcess.ADD_GUIDE)))
            RulerShape.Straight(x1 = dragStartX / width, y1 = dragStartY / height, x2 = dragX / width, y2 = dragY / height) else null
        RulerToolMode.EDIT -> null
    }

    private fun finish(width: Float, height: Float, closed: Boolean): Boolean {
        if (mode == RulerToolMode.SPECIAL) {
            val points = draft.mapIndexed { i, v -> v / if (i % 2 == 0) width else height }
            draft.clear()
            RulerCreation.specialCurve(RulerCreation.extras, points)?.let(::addSpecial) ?: onChanged()
            return points.size >= 4
        }
        if (draft.size < 4 || (closed && draft.size < 6)) { draft.clear(); onChanged(); return false }
        val shape = RulerShape.Path(points = draft.mapIndexed { i, v -> v / if (i % 2 == 0) width else height }, closed = closed, kind = pathKind())
        draft.clear()
        add(shape)
        return true
    }

    /** The curve ruler's Curve (spline, quadratic or cubic Bezier); the polyline ruler's straight segments. */
    private fun pathKind(): RulerPathKind = if (mode == RulerToolMode.CURVE) RulerCreation.curveKind(figureInput.curve) else RulerPathKind.POLYLINE

    private fun add(made: RulerShape) {
        val extras = RulerCreation.extras
        val shape = RulerCreation.scaled(made, extras.newScale)
        if (!extras.createsAtEditingLayer(mode.name)) { onCommitNewLayer(LayerRulers(shapes = listOf(shape))); return }
        val current = rulers ?: LayerRulers()
        val next = current.copy(shapes = current.shapes + shape, visible = true)
        rulers = next; selectedId = shape.id
        onCommit(next)
    }

    private fun addSpecial(ruler: app.inkloom.document.SpecialRuler) {
        // Only one special ruler snaps: the new one.
        if (!RulerCreation.extras.createsAtEditingLayer(mode.name)) { onCommitNewLayer(LayerRulers(specials = listOf(ruler))); return }
        val current = rulers ?: LayerRulers()
        val next = current.copy(specials = current.specials.map { it.copy(snap = false) } + ruler, visible = true)
        rulers = next
        onCommit(next)
    }

    private fun select(shape: RulerShape, pointIndex: Int) {
        selectedId = shape.id; editOriginal = shape; editPoint = pointIndex; onChanged()
    }

    private fun replace(shape: RulerShape) {
        val current = rulers ?: return
        rulers = current.copy(shapes = current.shapes.map { if (it.id == shape.id) shape else it })
    }

    /** The original shape with one control point, or the whole shape, moved by the drag. */
    private fun edited(original: RulerShape, width: Float, height: Float): RulerShape {
        val dx = (dragX - dragStartX) / width; val dy = (dragY - dragStartY) / height
        return when (original) {
            is RulerShape.Straight -> when (editPoint) {
                0 -> original.copy(x1 = original.x1 + dx, y1 = original.y1 + dy)
                1 -> original.copy(x2 = original.x2 + dx, y2 = original.y2 + dy)
                else -> original.copy(x1 = original.x1 + dx, y1 = original.y1 + dy, x2 = original.x2 + dx, y2 = original.y2 + dy)
            }
            is RulerShape.Path -> original.copy(points = original.points.mapIndexed { i, v ->
                if (editPoint >= 0 && i / 2 != editPoint) v else v + if (i % 2 == 0) dx else dy
            })
            is RulerShape.Guide -> original.copy(position = original.position + if (original.vertical) dx else dy)
        }
    }

    private fun handles(shape: RulerShape, width: Float, height: Float): List<Pair<Float, Float>> = when (shape) {
        is RulerShape.Straight -> listOf(shape.x1 * width to shape.y1 * height, shape.x2 * width to shape.y2 * height)
        is RulerShape.Path -> if (shape.kind == RulerPathKind.PEN || shape.kind == RulerPathKind.VECTOR) emptyList()
            else (0 until shape.pointCount).map { shape.points[it * 2] * width to shape.points[it * 2 + 1] * height }
        is RulerShape.Guide -> emptyList()
    }

    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.FILL }

    companion object {
        /** Preferences' ruler colour, at the rulers' own transparency. */
        val RULER_COLOR: Int get() = ActiveCanvasPreferences.value.let { guideColor(it.rulerColor, it.display.rulerOpacity) }
        /** Rulers that do not snap here (another layer's) in Preferences' non-snapping ruler colour. */
        val OTHER_LAYER_COLOR: Int get() = ActiveCanvasPreferences.value.display.let { guideColor(it.nonSnappingRulerColor, it.rulerOpacity) }
        const val PERSPECTIVE_COLOR = 0xD04D8DFF.toInt()
        const val HANDLE_DP = 14f
        const val LINE_DP = 12f
        const val TAP_DP = 6f
        const val DOUBLE_TAP_MS = 350L
        const val PEN_TOLERANCE_PX = 1.5f
        /** How close to a ruler, on screen, a stroke must start to snap to it. */
        const val SNAP_CAPTURE_DP = 28f
    }
}

/** Ruler tool commands from its properties panel. */
enum class RulerCommand { FINISH, CANCEL, DELETE }

/** Gives the canvas the rulers covering the active layer and the ruler tool settings, and saves ruler edits. */
internal fun bindCanvasRulers(view: InkCanvasView, page: app.inkloom.document.InkPage, activeLayerId: String,
                              settings: app.inkloom.settings.AppSettings, save: (String, LayerRulers?) -> Unit) {
    val projected = page.layers.map { layer -> layer.rulers?.let { layer.copy(rulers = RulerCrop.project(it, page.crop)) } ?: layer }
    // A frame folder set to act as a ruler gives its layers the frame outlines.
    val frameRulers = activeFrameFolder(page.layers, activeLayerId)?.takeIf { it.frame?.useAsRuler == true && it.id != activeLayerId }?.let { folder ->
        app.inkloom.document.FrameGeometry.asRulers(folder.frame!!).map { app.inkloom.document.ApplicableRuler(folder.id, it) }
    }.orEmpty()
    view.setRulers(app.inkloom.document.RulerScope.applicable(projected, activeLayerId) + frameRulers,
        page.layers.mapNotNull { layer -> layer.rulers?.let { layer.id to it } }.toMap(), page.crop,
        app.inkloom.document.RulerScope.perspective(projected, activeLayerId), app.inkloom.document.RulerScope.specials(projected, activeLayerId))
    view.snapToRulers = settings.snapToRulers
    app.inkloom.settings.ViewSnapCodec.decode(settings.viewSnap).let { snap ->
        view.snapToSpecialRulers = snap.snapToSpecialRuler
        view.showSelectionBorder = snap.selectionBorder
        view.showVectorPaths = snap.vectorPaths
        view.showToneArea = snap.toneArea
        view.greyPreview = snap.greyMode.takeIf { snap.greyPreview }
    }
    view.toolRulerSnapping = settings.toolRulerSnapping
    if (view.rulerTool.mode != settings.rulerToolMode) { view.rulerTool.cancelDraft(); view.rulerTool.mode = settings.rulerToolMode }
    view.rulerTool.polygonSides = settings.rulerPolygonSides
    view.rulerTool.pageWidth = view.pageModelWidth; view.rulerTool.pageDpi = page.dpi
    view.rulerTool.perspectiveProcess = settings.perspectiveProcess
    view.onSaveLayerRulers = save
    view.alignToTextPixels = settings.alignToTextPixels
    view.alignToVectorPaths = settings.alignToVectorPaths
}

/**
 * The app-wide special ruler and perspective guide of earlier versions move onto the active layer
 * once, as layer rulers; [onMoved] then clears them from the settings.
 */
internal fun moveAppWideRulers(view: InkCanvasView, settings: app.inkloom.settings.AppSettings, onMoved: () -> Unit) {
    if (settings.specialRulerMode == app.inkloom.document.SpecialRulerMode.NONE &&
        settings.perspectiveGuideMode == app.inkloom.document.PerspectiveGuideMode.NONE) return
    if (view.activeLayerId.isEmpty()) return
    val special = app.inkloom.document.SpecialRulerState(settings.specialRulerMode, settings.specialRulerAssisted, false, settings.specialRulerCenterX,
        settings.specialRulerCenterY, settings.specialRulerAngleDegrees, settings.specialRulerSpacing,
        app.inkloom.document.SpecialCurveRulers.unflatten(settings.specialRulerCurve))
    val perspective = app.inkloom.document.PerspectiveGuideState(settings.perspectiveGuideMode, settings.perspectiveGuideAssisted, false, listOf(
        app.inkloom.document.PerspectiveGuidePoint(settings.perspectivePoint1X, settings.perspectivePoint1Y),
        app.inkloom.document.PerspectiveGuidePoint(settings.perspectivePoint2X, settings.perspectivePoint2Y),
        app.inkloom.document.PerspectiveGuidePoint(settings.perspectivePoint3X, settings.perspectivePoint3Y)))
    if (view.appWideRulersMoved) return
    view.appWideRulersMoved = true
    view.editLayerRulers(view.activeLayerId) { app.inkloom.document.LegacyRulerMigration.moved(it, special, perspective) }
    onMoved()
}
