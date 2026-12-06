package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.ComicFrame
import app.inkloom.document.FrameCornerEdit
import app.inkloom.document.FrameGeometry
import app.inkloom.document.FigureInputGeometry
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.figureInput
import app.inkloom.document.FrameGutterKeep
import app.inkloom.document.PageSide
import app.inkloom.document.FrameHandle
import app.inkloom.document.FrameShapes
import app.inkloom.document.FrameToolMode
import app.inkloom.document.InkLayer
import kotlin.math.abs
import kotlin.math.hypot

/** A frame tool gesture for the host to turn into a page edit on the frame folder; page fractions. */
sealed interface FrameEditRequest {
    /** Divide the frame under the line's start (or middle) along the line. */
    data class Divide(val x1: Float, val y1: Float, val x2: Float, val y2: Float) : FrameEditRequest
    /** Add a rectangle frame. */
    data class AddRectangle(val left: Float, val top: Float, val right: Float, val bottom: Float, val rough: Boolean = false,
                            /** Adjust angle after fixed: the turn, radians, about the box's centre. */ val angle: Float = 0f) : FrameEditRequest
    /** Add the ellipse frame inscribed in the box. */
    data class AddEllipse(val left: Float, val top: Float, val right: Float, val bottom: Float, val angle: Float = 0f) : FrameEditRequest
    /** Add a frame with these corners: a closed polyline or a frame border pen outline. */
    data class AddPolygon(val points: List<Pair<Float, Float>>) : FrameEditRequest
    /** Cut the frame under the line along the drawn line, with [gap] page units between the pieces (null: by direction). */
    data class Cut(val points: List<Pair<Float, Float>>, val gap: Float? = null) : FrameEditRequest
    /** Move a corner or an edge; neighbouring frames follow. */
    data class Move(val handle: FrameHandle, val dx: Float, val dy: Float) : FrameEditRequest
    /** The folder's border: Draw border, its width and colour, from the Object tool. */
    data class Restyle(val drawBorder: Boolean, val lineWidth: Float, val colorArgb: Int) : FrameEditRequest
    /** CSP's side triangle: move side [index] of frame [frameId] out to the page edge. */
    data class ExtendToEdge(val frameId: String, val index: Int) : FrameEditRequest
    /** The Object tool's rotation handle: turn frame [frameId] by [radians] about its centre. */
    data class Rotate(val frameId: String, val radians: Float) : FrameEditRequest
    /** The Object tool's box handles: scale frame [frameId] by [sx] and [sy] about ([anchorX], [anchorY]). */
    data class Scale(val frameId: String, val sx: Float, val sy: Float, val anchorX: Float, val anchorY: Float) : FrameEditRequest
    /** The Object tool dragging a frame's line: move the whole frame [frameId]. */
    data class Translate(val frameId: String, val dx: Float, val dy: Float) : FrameEditRequest
}

/** The frame border folder that the active layer is, or lies in. */
internal fun activeFrameFolder(layers: List<InkLayer>, activeLayerId: String): InkLayer? {
    var layer = layers.firstOrNull { it.id == activeLayerId }
    while (layer != null) {
        if (layer.frame != null) return layer
        layer = layer.parentId?.let { id -> layers.firstOrNull { it.id == id } }
    }
    return null
}

/** The frame tool on the canvas; coordinates are view pixels, frames visible-page fractions. */
internal class FrameToolController(private val density: Float) {
    var mode = FrameToolMode.DIVIDE
        set(value) { if (field != value) { field = value; polyline.clear(); cut.clear(); turn.clear() } }
    /** The Object tool on a frame border folder: corners and sides edit as Edit frames, and a frame it selects can turn. */
    var objectTool = false
    /** Shift held: the Object tool turns frames in 45° steps. */
    var shift = false
    /** Adjust angle after fixed: the rectangle or ellipse frame waiting to be turned, view pixels. */
    private val turn = BalloonBoxTurn()
    private val transform = FrameObjectTransform(density).also { t ->
        t.snapMove = { frame, dx, dy ->
            if (!snapFrames) dx to dy
            else (SNAP_DP * density / viewScale).let { reach -> FrameBorderSnap.snappedFrame(frames, frame.id, dx, dy, reach / lastWidth, reach / lastHeight) }
        }
    }
    private var lastWidth = 1f
    private var lastHeight = 1f
    private val active get() = if (objectTool) FrameToolMode.EDIT else mode
    var folderId: String? = null
        set(value) { if (field != value) { field = value; polyline.clear(); cut.clear(); turn.clear() } }
    /** CSP's Create frame How to add: frames drawn go to a new frame border folder ([NEW_FOLDER]). */
    var newFolders = true
    /** CSP's Cut border: Shape of division, Snap angle step (null: free) and the polyline / spline gap (null: by direction). */
    var cutShape = app.inkloom.settings.FrameCutShape.STRAIGHT
        set(value) { if (field != value) { field = value; cut.clear() } }
    var cutStep: Float? = null
    var cutGap: Float? = null
    private val cut = FrameCutLine()
    private val cutting get() = active == FrameToolMode.DIVIDE || active == FrameToolMode.CUT
    /** The frame being drawn makes a new frame border folder. */
    val createsFolder: Boolean get() = active in CREATE_MODES && (newFolders || folderId == null)
    var frames: List<ComicFrame> = emptyList()
        set(value) { field = value; selected.retainAll(value.mapTo(hashSetOf()) { it.id }); if (value.none { it.id == transform.frameId }) transform.frameId = null }
    /** Page size in page units and how far neighbouring corners follow an edit, for the edit preview. */
    var pageWidth = 1f
    var pageHeight = 1f
    var follow = 0f
    var keep = FrameGutterKeep.HORIZONTAL_ADJACENT
    /** The Object tool's Snap to other frame borders, for corners and sides being moved. */
    var snapFrames = true
    /**
     * View > Snap > Snap to canvas edge/inner border: frames being drawn snap to these vertical
     * ([snapXs]) and horizontal ([snapYs]) lines, page fractions; empty when the switch is off.
     */
    var snapXs: List<Float> = emptyList()
    var snapYs: List<Float> = emptyList()
    val selected = linkedSetOf<String>()
    var onRequest: (String, FrameEditRequest) -> Unit = { _, _ -> }
    var onChanged: () -> Unit = {}
    var onRejected: () -> Unit = {}

    private var startX = 0f
    private var startY = 0f
    private var currentX = 0f
    private var currentY = 0f
    private var dragging = false
    private var viewScale = 1f
    private var handle: FrameHandle? = null
    /** The side triangle the contact began on: frame id and side index. */
    private var triangle: Pair<String, Int>? = null
    private val stroke = ArrayList<Pair<Float, Float>>()
    /** The frame pen's Stabilization and Post correction. */
    private val pen = PenStrokeInput(app.inkloom.settings.StrokeInputTool.FRAME_PEN)
    private val drawsWithPen get() = active == FrameToolMode.PEN
    /** Corners of the polyline frame being placed, view pixels. */
    private val polyline = ArrayList<Pair<Float, Float>>()

    /** Whether an Object tool contact at the point edits frames: the box handles or knob, a corner, side or triangle, or a frame. */
    fun objectHit(x: Float, y: Float, width: Float, height: Float, scale: Float): Boolean = folderId != null &&
        (transform.hits(frames, x, y, width, height, scale) || triangleAt(x, y, width, height, scale) != null ||
            FrameCornerEdit.handleAt(frames, x / width, y / height, CORNER_DP * density / scale * pageWidth / width,
                EDGE_DP * density / scale * pageWidth / width, pageWidth, pageHeight) != null || FrameGeometry.frameAt(frames, x / width, y / height) != null)

    fun down(rawX: Float, rawY: Float, width: Float, height: Float, scale: Float) {
        if (folderId == null && !createsFolder) { onRejected(); return }
        viewScale = scale
        lastWidth = width.coerceAtLeast(1f); lastHeight = height.coerceAtLeast(1f)
        if (objectTool && transform.begin(frames, rawX, rawY, width, height, scale)) { dragging = true; onChanged(); return }
        if (turn.active && active in TURN_MODES) {
            turn.press(rawX, rawY); startX = rawX; startY = rawY; currentX = rawX; currentY = rawY
            stroke.clear(); stroke += rawX to rawY; dragging = true; onChanged(); return
        }
        val (x, y) = snapped(rawX, rawY, width, height)
        startX = x; startY = y; currentX = x; currentY = y
        triangle = if (active != FrameToolMode.EDIT) null else triangleAt(rawX, rawY, width, height, scale)
        handle = if (active != FrameToolMode.EDIT || triangle != null) null else FrameCornerEdit.handleAt(frames, x / width, y / height,
            CORNER_DP * density / scale * pageWidth / width, EDGE_DP * density / scale * pageWidth / width, pageWidth, pageHeight)
        // CSP's Object tool: a side moves by its middle handle; grabbed anywhere else, its line moves the whole frame.
        handle?.takeIf { objectTool && it.edge && !nearSideMiddle(it, rawX, rawY, width, height, scale) }?.let { side ->
            handle = null; transform.beginMove(side.frameId, rawX, rawY); dragging = true; onChanged(); return
        }
        dragging = active != FrameToolMode.EDIT || handle != null || triangle != null || objectTool
        stroke.clear(); stroke += x to y
        if (drawsWithPen) { pen.begin(scale, scale); pen.steady(x, y) }
        onChanged()
    }

    fun move(rawX: Float, rawY: Float, width: Float = 0f, height: Float = 0f) {
        if (!dragging) return
        if (transform.busy) { transform.drag(rawX, rawY, shift); onChanged(); return }
        if (turn.active) { turn.drag(rawX, rawY, figureInput.snapAngleDegrees); currentX = rawX; currentY = rawY; stroke += rawX to rawY; onChanged(); return }
        val (x, y) = if (width > 0f && height > 0f) snapped(rawX, rawY, width, height) else rawX to rawY
        currentX = x; currentY = y
        val last = stroke.last()
        val (px, py) = if (drawsWithPen) pen.steady(x, y) else x to y
        if (hypot(px - last.first, py - last.second) >= STEP_DP * density / viewScale) stroke += px to py
        onChanged()
    }

    fun up(rawX: Float, rawY: Float, width: Float, height: Float, scale: Float) {
        if (!dragging) return
        if (transform.busy) {
            dragging = false
            transform.drag(rawX, rawY, shift)
            val request = transform.end(frames, width, height, pageWidth, pageHeight)
            folderId?.let { folder -> request?.let { onRequest(folder, it) } }
            onChanged(); return
        }
        turn.box?.takeIf { active in TURN_MODES }?.let { b ->
            dragging = false
            // A tap fixes the turned frame; drags only turn it.
            if ((stroke + (rawX to rawY)).maxOf { (px, py) -> hypot(px - startX, py - startY) } < dragStartSlopPx() / scale) {
                val folder = if (createsFolder) NEW_FOLDER else folderId
                val l = b[0] / width; val t = b[1] / height; val r = b[2] / width; val bt = b[3] / height
                folder?.let { onRequest(it, if (active == FrameToolMode.ELLIPSE) FrameEditRequest.AddEllipse(l, t, r, bt, turn.angle)
                    else FrameEditRequest.AddRectangle(l, t, r, bt, rough = active == FrameToolMode.ROUGH_RECTANGLE, angle = turn.angle)) }
                turn.clear()
            }
            stroke.clear(); onChanged(); return
        }
        val (x, y) = snapped(rawX, rawY, width, height)
        dragging = false; currentX = x; currentY = y
        val folder = if (createsFolder) NEW_FOLDER else folderId ?: return
        // A tap never travels: a closed freehand frame ends where it began but is not a tap.
        val travel = (stroke + (x to y)).maxOf { (px, py) -> hypot(px - startX, py - startY) }
        val tap = travel < dragStartSlopPx() / scale
        if (objectTool && tap) transform.frameId = handle?.frameId ?: triangle?.first ?: FrameGeometry.frameAt(frames, x / width, y / height)?.let { frames[it].id }
        fun fractions(points: List<Pair<Float, Float>>) = points.map { (px, py) -> px / width to py / height }
        fun box(build: (Float, Float, Float, Float) -> FrameEditRequest) = dragBox(width, height).let { b ->
            if (figureInput.adjustAngle) turn.begin(b) else onRequest(folder, build(b[0] / width, b[1] / height, b[2] / width, b[3] / height))
        }
        when (active) {
            FrameToolMode.DIVIDE, FrameToolMode.CUT -> if (cutShape != app.inkloom.settings.FrameCutShape.STRAIGHT) {
                if (tap) cut.tap(x, y, CORNER_DP * density / scale)?.let { line -> onRequest(folder, FrameEditRequest.Cut(fractions(FrameCutLine.line(cutShape, line)), cutGap)) }
            } else if (!tap) {
                // As in CSP, near-horizontal or near-vertical drags are straightened.
                var ex = x; var ey = y
                if (cutStep == null) { if (abs(ey - startY) < abs(ex - startX) * .08f) ey = startY else if (abs(ex - startX) < abs(ey - startY) * .08f) ex = startX }
                onRequest(folder, FrameEditRequest.Divide(startX / width, startY / height, ex / width, ey / height))
            }
            FrameToolMode.RECTANGLE -> if (!tap) box(FrameEditRequest::AddRectangle)
            FrameToolMode.ROUGH_RECTANGLE -> if (!tap) box { l, t, r, b -> FrameEditRequest.AddRectangle(l, t, r, b, rough = true) }
            FrameToolMode.ELLIPSE -> if (!tap) box(FrameEditRequest::AddEllipse)
            FrameToolMode.POLYLINE -> placeCorner(folder, x, y, scale, ::fractions)
            FrameToolMode.PEN -> if (!tap) {
                stroke += pen.steady(x, y)
                val line = FrameShapes.simplifyOpen(pen.corrected(stroke, closed = true), SIMPLIFY_DP * density / scale)
                if (line.size >= 3) onRequest(folder, FrameEditRequest.AddPolygon(fractions(line)))
            }
            FrameToolMode.EDIT -> triangle?.takeIf { tap }?.let { (id, index) -> onRequest(folder, FrameEditRequest.ExtendToEdge(id, index)) }
                ?: handle?.takeIf { !tap }?.let { h -> moveOf(h, x, y, width, height).let { (dx, dy) -> onRequest(folder, FrameEditRequest.Move(h, dx, dy)) } }
            FrameToolMode.SELECT -> if (tap) FrameGeometry.frameAt(frames, x / width, y / height)?.let { index ->
                val id = frames[index].id
                if (!selected.remove(id)) selected += id
            }
        }
        handle = null; triangle = null; stroke.clear()
        onChanged()
    }

    /** The move of [h] to ([x], [y]) in page fractions, snapped to other frames' sides when Snap to other frame borders is on. */
    private fun moveOf(h: app.inkloom.document.FrameHandle, x: Float, y: Float, width: Float, height: Float): Pair<Float, Float> {
        val dx = (x - startX) / width; val dy = (y - startY) / height
        if (!snapFrames) return dx to dy
        val reach = SNAP_DP * density / viewScale
        return FrameBorderSnap.snapped(frames, h, dx, dy, reach / width, reach / height)
    }

    /** ([x], [y]) moved onto the nearest snap line within reach on each axis, for drawing new frames. */
    private fun snapped(x: Float, y: Float, width: Float, height: Float): Pair<Float, Float> {
        // Cut border's Snap angle: a straight division from where it began, a polyline from its last point.
        if (cutting) {
            val anchor = if (cutShape == app.inkloom.settings.FrameCutShape.STRAIGHT) (startX to startY).takeIf { dragging } else cut.points.lastOrNull()
            return anchor?.let { (ax, ay) -> FrameCutLine.stepped(ax, ay, x, y, cutStep) } ?: (x to y)
        }
        if (active !in SNAPPING_MODES) return x to y
        val reach = SNAP_DP * density / viewScale
        fun nearest(value: Float, lines: List<Float>, size: Float) =
            lines.map { it * size }.minByOrNull { abs(it - value) }?.takeIf { abs(it - value) <= reach } ?: value
        val edge = nearest(x, snapXs, width) to nearest(y, snapYs, height)
        // Continuous curve's Snap angle: each side of a polyline frame turns in steps from the last corner.
        val last = polyline.lastOrNull()?.takeIf { active == FrameToolMode.POLYLINE } ?: return edge
        return FigureInputGeometry.lineEnd(last.first, last.second, edge.first, edge.second, figureInput, width / pageWidth, height / pageHeight)
    }

    private val figureInput get() = ActiveCanvasPreferences.value.figureInput(FigureInputTool.FRAME)

    /** The rectangle or ellipse frame being dragged, under Start from center and Aspect type: left, top, right, bottom in view pixels. */
    private fun dragBox(width: Float, height: Float): FloatArray {
        val b = FigureInputGeometry.box(startX, startY, currentX, currentY, figureInput, width / pageWidth, height / pageHeight)
        return floatArrayOf(minOf(b[0], b[2]), minOf(b[1], b[3]), maxOf(b[0], b[2]), maxOf(b[1], b[3]))
    }

    /** The side triangles of every frame, view pixels: frame id, side index and the triangle's centre. */
    private fun triangles(width: Float, height: Float, scale: Float): List<Triple<String, Int, Pair<Float, Float>>> {
        val offset = TRIANGLE_OFFSET_DP * density / scale
        return frames.flatMap { frame -> (0 until frame.count).mapNotNull { i ->
            val side = FrameCornerEdit.outwardSide(frame, i, pageWidth, pageHeight) ?: return@mapNotNull null
            val next = (i + 1) % frame.count
            val mx = (frame.x(i) + frame.x(next)) / 2f * width; val my = (frame.y(i) + frame.y(next)) / 2f * height
            val (dx, dy) = when (side) { PageSide.LEFT -> -1f to 0f; PageSide.RIGHT -> 1f to 0f; PageSide.TOP -> 0f to -1f; PageSide.BOTTOM -> 0f to 1f }
            // Inside the frame, just off the side, so it never sits on a neighbour across the gutter.
            Triple(frame.id, i, (mx - dx * offset) to (my - dy * offset))
        } }
    }

    private fun triangleAt(x: Float, y: Float, width: Float, height: Float, scale: Float): Pair<String, Int>? =
        triangles(width, height, scale).firstOrNull { (_, _, c) -> hypot(c.first - x, c.second - y) <= TRIANGLE_DP * density / scale }
            ?.let { (id, index, _) -> id to index }

    /** A polyline frame closes on a tap at its first corner, or a second tap on its last one. */
    private fun placeCorner(folder: String, x: Float, y: Float, scale: Float, fractions: (List<Pair<Float, Float>>) -> List<Pair<Float, Float>>) {
        val reach = CORNER_DP * density / scale
        fun near(p: Pair<Float, Float>) = hypot(x - p.first, y - p.second) <= reach
        when {
            polyline.size >= 3 && (near(polyline.first()) || near(polyline.last())) -> {
                onRequest(folder, FrameEditRequest.AddPolygon(fractions(polyline.toList())))
                polyline.clear()
            }
            polyline.isNotEmpty() && near(polyline.last()) -> Unit
            else -> polyline += x to y
        }
    }

    /** True when ([x], [y]) is within reach of the middle of side [h]. */
    private fun nearSideMiddle(h: app.inkloom.document.FrameHandle, x: Float, y: Float, width: Float, height: Float, scale: Float): Boolean {
        val frame = frames.firstOrNull { it.id == h.frameId } ?: return false
        val next = (h.index + 1) % frame.count
        val mx = (frame.x(h.index) + frame.x(next)) / 2f * width; val my = (frame.y(h.index) + frame.y(next)) / 2f * height
        return hypot(x - mx, y - my) <= CORNER_DP * density / scale
    }

    fun cancel() { transform.cancel(); dragging = false; handle = null; triangle = null; stroke.clear(); onChanged() }

    fun draw(canvas: Canvas, width: Float, height: Float, scale: Float) {
        if (folderId == null && !createsFolder) return
        paint.strokeWidth = 1.5f * density / scale
        val shown = if (transform.busy) transform.shown(frames, width, height, pageWidth, pageHeight) else handle?.takeIf { dragging }?.let { h -> moveOf(h, currentX, currentY, width, height).let { (dx, dy) -> FrameCornerEdit.moved(frames, h, dx, dy,
            follow, pageWidth, pageHeight, keep) } } ?: frames
        shown.forEach { frame ->
            path.reset(); path.moveTo(frame.x(0) * width, frame.y(0) * height)
            for (i in 1 until frame.count) path.lineTo(frame.x(i) * width, frame.y(i) * height)
            path.close()
            if (frame.id in selected) canvas.drawPath(path, fill)
            canvas.drawPath(path, paint)
            if (active == FrameToolMode.EDIT) for (i in 0 until frame.count) dot(canvas, frame.x(i) * width, frame.y(i) * height, scale)
            if (objectTool) for (i in 0 until frame.count) (i + 1).rem(frame.count).let { n ->
                dot(canvas, (frame.x(i) + frame.x(n)) / 2f * width, (frame.y(i) + frame.y(n)) / 2f * height, scale)
            }
        }
        drawPolyline(canvas, scale)
        drawCut(canvas, scale)
        turn.box?.takeIf { active in TURN_MODES }?.let { b -> drawTurn(canvas, b, scale) }
        if (active == FrameToolMode.EDIT && !(dragging && (handle != null || transform.busy))) drawTriangles(canvas, width, height, scale)
        if (objectTool && !(dragging && handle != null)) transform.draw(canvas, shown, width, height, scale, paint, handleFill)
        if (!dragging) return
        paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
        when (active) {
            FrameToolMode.DIVIDE, FrameToolMode.CUT -> if (cutShape == app.inkloom.settings.FrameCutShape.STRAIGHT) canvas.drawLine(startX, startY, currentX, currentY, paint)
                else cut.points.lastOrNull()?.let { (px, py) -> canvas.drawLine(px, py, currentX, currentY, paint) }
            FrameToolMode.RECTANGLE, FrameToolMode.ROUGH_RECTANGLE -> dragBox(width, height).let { b -> canvas.drawRect(b[0], b[1], b[2], b[3], paint) }
            FrameToolMode.ELLIPSE -> dragBox(width, height).let { b -> canvas.drawOval(b[0], b[1], b[2], b[3], paint) }
            FrameToolMode.PEN -> {
                path.reset(); path.moveTo(stroke.first().first, stroke.first().second)
                stroke.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
                path.lineTo(currentX, currentY)
                path.close()
                canvas.drawPath(path, paint)
            }
            FrameToolMode.POLYLINE -> polyline.lastOrNull()?.let { (px, py) -> canvas.drawLine(px, py, currentX, currentY, paint) }
            FrameToolMode.EDIT, FrameToolMode.SELECT -> Unit
        }
        paint.pathEffect = null
    }

    private fun drawTurn(canvas: Canvas, b: FloatArray, scale: Float) {
        paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
        canvas.save()
        canvas.rotate(turn.degrees, (b[0] + b[2]) / 2f, (b[1] + b[3]) / 2f)
        if (active == FrameToolMode.ELLIPSE) canvas.drawOval(b[0], b[1], b[2], b[3], paint) else canvas.drawRect(b[0], b[1], b[2], b[3], paint)
        canvas.restore()
        paint.pathEffect = null
    }

    /** CSP's side triangles: each points at the page edge its side would move to. */
    private fun drawTriangles(canvas: Canvas, width: Float, height: Float, scale: Float) {
        val r = TRIANGLE_SIZE_DP * density / scale
        triangles(width, height, scale).forEach { (id, index, c) ->
            val frame = frames.first { it.id == id }
            val (dx, dy) = when (FrameCornerEdit.outwardSide(frame, index, pageWidth, pageHeight)) {
                PageSide.LEFT -> -1f to 0f; PageSide.RIGHT -> 1f to 0f; PageSide.TOP -> 0f to -1f; else -> 0f to 1f
            }
            path.reset()
            path.moveTo(c.first + dx * r, c.second + dy * r)
            path.lineTo(c.first - dx * r * .6f - dy * r, c.second - dy * r * .6f + dx * r)
            path.lineTo(c.first - dx * r * .6f + dy * r, c.second - dy * r * .6f - dx * r)
            path.close()
            canvas.drawPath(path, handleFill)
            canvas.drawPath(path, paint)
        }
    }

    private fun drawPolyline(canvas: Canvas, scale: Float) {
        if (active != FrameToolMode.POLYLINE || polyline.isEmpty()) return
        path.reset(); path.moveTo(polyline.first().first, polyline.first().second)
        polyline.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
        canvas.drawPath(path, paint)
        polyline.forEach { (px, py) -> dot(canvas, px, py, scale) }
    }

    private fun drawCut(canvas: Canvas, scale: Float) {
        if (!cutting || cut.points.isEmpty()) return
        val line = FrameCutLine.line(cutShape, cut.points)
        path.reset(); path.moveTo(line.first().first, line.first().second)
        line.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
        canvas.drawPath(path, paint)
        cut.points.forEach { (px, py) -> dot(canvas, px, py, scale) }
    }

    private fun dot(canvas: Canvas, x: Float, y: Float, scale: Float) {
        val r = 3f * density / scale
        canvas.drawRect(x - r, y - r, x + r, y + r, handleFill)
        canvas.drawRect(x - r, y - r, x + r, y + r, paint)
    }

    /** The polyline frame being placed has corners; Android tests read this. */
    val placingPolyline: Boolean get() = polyline.isNotEmpty()

    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xE02F80ED.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(60, 47, 128, 237) }
    private val handleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.WHITE }

    companion object {
        /** The folder ID of requests that make a new frame border folder. */
        const val NEW_FOLDER = "\u0000new-frame-folder"
        private const val TAP_DP = 6f
        private const val CORNER_DP = 16f
        private const val EDGE_DP = 10f
        private const val STEP_DP = 1.5f
        private const val SIMPLIFY_DP = 1.2f
        private const val SNAP_DP = 10f
        private const val TRIANGLE_OFFSET_DP = 14f
        private const val TRIANGLE_SIZE_DP = 6f
        private const val TRIANGLE_DP = 14f
        private val TURN_MODES = setOf(FrameToolMode.RECTANGLE, FrameToolMode.ROUGH_RECTANGLE, FrameToolMode.ELLIPSE)
        private val SNAPPING_MODES = setOf(FrameToolMode.RECTANGLE, FrameToolMode.ROUGH_RECTANGLE, FrameToolMode.ELLIPSE, FrameToolMode.POLYLINE)
        private val CREATE_MODES = setOf(FrameToolMode.RECTANGLE, FrameToolMode.ROUGH_RECTANGLE, FrameToolMode.ELLIPSE, FrameToolMode.POLYLINE, FrameToolMode.PEN)
    }
}
