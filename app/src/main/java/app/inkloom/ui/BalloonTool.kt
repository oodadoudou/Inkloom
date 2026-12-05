package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import app.inkloom.document.BalloonGesture
import app.inkloom.document.BalloonToolEdits
import app.inkloom.document.FigureInputGeometry
import app.inkloom.document.FrameShapes
import app.inkloom.document.InkPage
import app.inkloom.document.PageCropTransform
import app.inkloom.document.ShapeVertex
import app.inkloom.settings.AppSettings
import app.inkloom.settings.BalloonTool
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.figureInput
import kotlin.math.hypot

/**
 * The Comic tool's balloon sub tools on the canvas, as CSP's Balloon tool group: drag an ellipse,
 * tap the points of a curve balloon (a tap on the first point closes it), draw a balloon with the
 * Balloon pen, or drag a tail out of a balloon. Points are in the canvas's page pixels, as the
 * frame tool gets them; [onGesture] receives them in page units.
 */
internal class BalloonToolController(private val density: Float) {
    var tool: BalloonTool? = null
    /** The curve balloon's Curve and the box balloon's Roundness of corner, from the tool settings. */
    var curveKind: app.inkloom.settings.PolylineCurve = app.inkloom.settings.PolylineCurve.SPLINE
    var corner: Float? = null
    var pageWidth = 1f
    var pageHeight = 1f
    var onGesture: (BalloonGesture) -> Unit = {}
    /** Whether a tail may start at this page point: inside a balloon. */
    var balloonAt: (Float, Float) -> String? = { _, _ -> null }
    var onChanged: () -> Unit = {}
    var onRejected: () -> Unit = {}

    val active: Boolean get() = tool != null

    private var dragging = false
    private var startX = 0f; private var startY = 0f
    private var currentX = 0f; private var currentY = 0f
    private var tailBalloon: String? = null
    private val stroke = ArrayList<Pair<Float, Float>>()
    /** The balloon pen's Stabilization and Post correction. */
    private val pen = PenStrokeInput(app.inkloom.settings.StrokeInputTool.BALLOON_PEN)
    private val drawsWithPen get() = tool == BalloonTool.PEN || tool?.tail == true
    /** Adjust angle after fixed: the box balloon waiting to be turned. */
    private val turn = BalloonBoxTurn()
    /** The curve balloon's placed points. */
    private val curve = ArrayList<Pair<Float, Float>>()

    fun down(x: Float, y: Float, width: Float, height: Float, scale: Float) {
        startX = x; startY = y; currentX = x; currentY = y
        viewWidth = width
        stroke.clear(); stroke += x to y
        if (turn.active) { turn.press(x, y); dragging = true; onChanged(); return }
        if (drawsWithPen) { pen.begin(scale, scale); pen.steady(x, y) }
        tailBalloon = null
        if (tool?.tail == true) {
            tailBalloon = balloonAt(x / width * pageWidth, y / height * pageHeight)
            if (tailBalloon == null) { onRejected(); dragging = false; return }
        }
        dragging = true
        onChanged()
    }

    fun move(x: Float, y: Float, scale: Float) {
        if (!dragging) return
        currentX = x; currentY = y
        if (turn.active) { turn.drag(x, y, figureInput.snapAngleDegrees); stroke += x to y; onChanged(); return }
        snapToAngle()
        val last = stroke.last()
        val (px, py) = if (drawsWithPen) pen.steady(x, y) else x to y
        if (hypot(px - last.first, py - last.second) >= STEP_DP * density / scale) stroke += px to py
        onChanged()
    }

    fun up(x: Float, y: Float, width: Float, height: Float, scale: Float) {
        if (!dragging) return
        dragging = false; currentX = x; currentY = y
        turn.box?.let { b ->
            // A tap fixes the turned balloon.
            if (stroke.maxOf { (px, py) -> hypot(px - startX, py - startY) } < cspDragStartPx() / scale) { emitBox(b, width, height, turn.degrees); turn.clear() }
            stroke.clear(); onChanged(); return
        }
        snapToAngle()
        stroke += if (drawsWithPen) pen.steady(x, y) else x to y
        val tap = stroke.maxOf { (px, py) -> hypot(px - startX, py - startY) } < cspDragStartPx() / scale
        fun page(points: List<Pair<Float, Float>>) = points.map { (px, py) -> ShapeVertex(px / width * pageWidth, py / height * pageHeight) }
        when (tool) {
            BalloonTool.ELLIPSE, BalloonTool.ROUNDED, BalloonTool.RECTANGLE, BalloonTool.ROUGH_ROUNDED -> if (!tap) ellipseBox().let { b ->
                if (figureInput.adjustAngle) turn.begin(b) else emitBox(b, width, height, 0f)
            }
            BalloonTool.PEN -> if (!tap) {
                val line = FrameShapes.simplifyOpen(pen.corrected(stroke, closed = true), SIMPLIFY_DP * density / scale)
                if (line.size >= 3) onGesture(BalloonGesture.Outline(page(line), smooth = false))
            }
            BalloonTool.CURVE -> {
                val reach = CLOSE_DP * density / scale
                val first = curve.firstOrNull()
                if (first != null && curve.size >= 3 && hypot(x - first.first, y - first.second) <= reach) {
                    onGesture(BalloonToolEdits.curveOutline(page(curve), curveKind))
                    curve.clear()
                } else if (curve.lastOrNull()?.let { hypot(x - it.first, y - it.second) <= reach } != true) curve += currentX to currentY
            }
            BalloonTool.TAIL, BalloonTool.ROUND_TAIL -> tailBalloon?.takeIf { !tap }?.let { id ->
                onGesture(BalloonGesture.Tail(id, page(FrameShapes.simplifyOpen(pen.corrected(stroke), SIMPLIFY_DP * density / scale))))
            }
            null -> Unit
        }
        stroke.clear()
        onChanged()
    }

    fun cancel() { dragging = false; stroke.clear(); onChanged() }

    private fun emitBox(b: FloatArray, width: Float, height: Float, degrees: Float) {
        val shape = when (tool) {
            BalloonTool.ROUNDED, BalloonTool.ROUGH_ROUNDED -> app.inkloom.document.BalloonShape.ROUNDED
            BalloonTool.RECTANGLE -> app.inkloom.document.BalloonShape.RECTANGLE
            else -> app.inkloom.document.BalloonShape.ELLIPSE
        }
        onGesture(BalloonGesture.Ellipse(b[0] / width * pageWidth, b[1] / height * pageHeight, b[2] / width * pageWidth, b[3] / height * pageHeight,
            shape, corner, degrees, rough = tool == BalloonTool.ROUGH_ROUNDED))
    }

    private var viewWidth = 1f
    private val figureInput get() = app.inkloom.ui.ActiveCanvasPreferences.value.figureInput(FigureInputTool.BALLOON)

    /** The ellipse balloon being dragged, under Start from center and Aspect type, in view pixels. */
    private fun ellipseBox(): FloatArray {
        val unit = viewWidth / pageWidth.coerceAtLeast(1f)
        return FigureInputGeometry.box(startX, startY, currentX, currentY, figureInput, unit, unit)
    }

    /** Continuous curve's Snap angle: the curve balloon's next point turns about the last one in steps. */
    private fun snapToAngle() {
        val last = curve.lastOrNull()?.takeIf { tool == BalloonTool.CURVE } ?: return
        val (x, y) = FigureInputGeometry.lineEnd(last.first, last.second, currentX, currentY, figureInput)
        currentX = x; currentY = y
    }

    /** Leaving the curve balloon drops its unfinished points. */
    fun reset() { curve.clear(); turn.clear(); cancel() }

    fun draw(canvas: Canvas, scale: Float) {
        paint.strokeWidth = 1.5f * density / scale
        paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
        if (curve.isNotEmpty()) {
            path.reset(); path.moveTo(curve.first().first, curve.first().second)
            curve.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
            canvas.drawPath(path, paint)
            curve.forEach { (px, py) -> val r = 3f * density / scale; canvas.drawRect(px - r, py - r, px + r, py + r, paint) }
        }
        turn.box?.let { b -> BalloonBoxTurn.drawBox(canvas, b, tool, corner, turn.degrees, paint) }
        if (dragging && !turn.active) when (tool) {
            BalloonTool.ELLIPSE, BalloonTool.ROUNDED, BalloonTool.RECTANGLE, BalloonTool.ROUGH_ROUNDED -> BalloonBoxTurn.drawBox(canvas, ellipseBox(), tool, corner, 0f, paint)
            BalloonTool.PEN, BalloonTool.TAIL, BalloonTool.ROUND_TAIL -> {
                path.reset(); path.moveTo(stroke.first().first, stroke.first().second)
                stroke.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
                path.lineTo(currentX, currentY)
                if (tool == BalloonTool.PEN) path.close()
                canvas.drawPath(path, paint)
            }
            BalloonTool.CURVE -> curve.lastOrNull()?.let { (px, py) -> canvas.drawLine(px, py, currentX, currentY, paint) }
            null -> Unit
        }
        paint.pathEffect = null
    }

    private val path = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xE02F80ED.toInt() }

    private companion object {
        const val TAP_DP = 6f
        const val STEP_DP = 1.5f
        const val SIMPLIFY_DP = 1.2f
        const val CLOSE_DP = 16f
    }
}

/**
 * Binds the balloon tools to the page: a drawn balloon is stored on the current layer (or the
 * layer of the text it takes in), a tail on the balloon it was drawn from.
 */
@Composable
internal fun BalloonToolBinding(view: InkCanvasView, page: InkPage, activeLayerId: String, settings: AppSettings, drawingColor: Int) {
    val bridge = androidx.compose.runtime.rememberUpdatedState(LocalEditorBridge.current)
    SideEffect {
        val controller = view.balloonTool
        val tool = settings.balloonTool.tool
        if (tool != controller.tool) controller.reset()
        controller.tool = tool
        controller.curveKind = settings.balloonTool.curve
        controller.corner = settings.balloonTool.corner(tool)
        // Gestures come in page units of the visible (cropped) page.
        val shown = PageCropTransform.project(page)
        controller.pageWidth = shown.width
        controller.pageHeight = shown.height
        controller.balloonAt = { x, y -> BalloonToolPlacement.tailBalloonAt(shown, x, y)?.id }
        controller.onGesture = { gesture ->
            val elements = BalloonToolPlacement.elements(page, gesture, settings.balloonTool, drawingColor, view.secondaryInkColor, activeLayerId)
            fun put(element: app.inkloom.document.PageElement) { bridge.value?.putElement?.invoke(element) }
            val made = elements.singleOrNull() as? app.inkloom.document.PageElement.Balloon
            val create = view.onStyledLayerCreationRequested
            // CSP's How to add: a new balloon layer unless the selected layer is one (or Create new layer is chosen).
            if (gesture !is BalloonGesture.Tail && made != null && create != null && BalloonLayerInsert.needsNewLayer(page, made, activeLayerId, settings.balloonTool)) {
                create(activeLayerId, BalloonLayerInsert.style(settings.balloonTool, settings.language, view.basicExpression)) { id -> view.post { put(made.copy(layerId = id)) } }
            } else {
                val refused = elements.firstNotNullOfOrNull { BalloonToolPlacement.refusal(page, it.layerId) }
                if (refused != null) view.reportLayerEditRejection(refused) else elements.forEach(::put)
            }
        }
    }
}

/** Balloon tool gestures, drawn on the visible (cropped) page, as elements kept in whole-page fractions. */
internal object BalloonToolPlacement {
    /**
     * The balloon a tail drawn from ([x], [y]) on [shown], the visible page, attaches to: one on a shown,
     * unlocked layer, and not a flash, which draws no tails.
     */
    fun tailBalloonAt(shown: InkPage, x: Float, y: Float): app.inkloom.document.PageElement.Balloon? {
        val open = shown.layers.filter { it.visible && !it.locked }.mapTo(hashSetOf()) { it.id }
        return BalloonToolEdits.balloonAt(shown.copy(elements = shown.elements.filter { it !is app.inkloom.document.PageElement.Balloon || (it.layerId in open && it.flash == null) }), x, y)
    }

    /** Why a balloon cannot go on [layerId] of [page]: the layer, or a folder it is in, is locked or hidden. */
    fun refusal(page: InkPage, layerId: String): app.inkloom.document.LayerEditingTarget.Rejection? {
        val layer = page.layers.firstOrNull { it.id == layerId } ?: return app.inkloom.document.LayerEditingTarget.Rejection.MISSING
        return when {
            app.inkloom.document.LayerHierarchy.effectiveLocked(page.layers, layer) -> app.inkloom.document.LayerEditingTarget.Rejection.LOCKED
            !app.inkloom.document.LayerHierarchy.effectiveVisible(page.layers, layer) -> app.inkloom.document.LayerEditingTarget.Rejection.HIDDEN
            else -> null
        }
    }

    /** What [gesture] (page units of the visible page) stores on [page], in whole-page fractions. */
    fun elements(page: InkPage, gesture: BalloonGesture, settings: app.inkloom.settings.BalloonToolSettings, main: Int, sub: Int, layerId: String): List<app.inkloom.document.PageElement> {
        val shown = PageCropTransform.project(page)
        val made = when (gesture) {
            is BalloonGesture.Tail -> (shown.elements.firstOrNull { it.id == gesture.balloonId } as? app.inkloom.document.PageElement.Balloon)
                ?.let { BalloonToolEdits.withTail(shown, it, gesture.path, settings) }?.let(::listOf).orEmpty()
            else -> BalloonToolEdits.create(shown, gesture, settings, main, sub, layerId)
        }
        return made.map { PageCropTransform.unproject(it, page.crop) }
    }
}
