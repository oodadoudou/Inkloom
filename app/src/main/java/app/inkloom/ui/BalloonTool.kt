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
    private val drawsWithPen get() = tool == BalloonTool.PEN || tool == BalloonTool.TAIL
    /** The curve balloon's placed points. */
    private val curve = ArrayList<Pair<Float, Float>>()

    fun down(x: Float, y: Float, width: Float, height: Float, scale: Float) {
        startX = x; startY = y; currentX = x; currentY = y
        viewWidth = width
        stroke.clear(); stroke += x to y
        if (drawsWithPen) { pen.begin(scale, scale); pen.steady(x, y) }
        tailBalloon = null
        if (tool == BalloonTool.TAIL) {
            tailBalloon = balloonAt(x / width * pageWidth, y / height * pageHeight)
            if (tailBalloon == null) { onRejected(); dragging = false; return }
        }
        dragging = true
        onChanged()
    }

    fun move(x: Float, y: Float, scale: Float) {
        if (!dragging) return
        currentX = x; currentY = y
        snapToAngle()
        val last = stroke.last()
        val (px, py) = if (drawsWithPen) pen.steady(x, y) else x to y
        if (hypot(px - last.first, py - last.second) >= STEP_DP * density / scale) stroke += px to py
        onChanged()
    }

    fun up(x: Float, y: Float, width: Float, height: Float, scale: Float) {
        if (!dragging) return
        dragging = false; currentX = x; currentY = y
        snapToAngle()
        stroke += if (drawsWithPen) pen.steady(x, y) else x to y
        val tap = stroke.maxOf { (px, py) -> hypot(px - startX, py - startY) } < cspDragStartPx() / scale
        fun page(points: List<Pair<Float, Float>>) = points.map { (px, py) -> ShapeVertex(px / width * pageWidth, py / height * pageHeight) }
        when (tool) {
            BalloonTool.ELLIPSE -> if (!tap) ellipseBox().let { b ->
                onGesture(BalloonGesture.Ellipse(b[0] / width * pageWidth, b[1] / height * pageHeight, b[2] / width * pageWidth, b[3] / height * pageHeight))
            }
            BalloonTool.PEN -> if (!tap) {
                val line = FrameShapes.simplifyOpen(pen.corrected(stroke, closed = true), SIMPLIFY_DP * density / scale)
                if (line.size >= 3) onGesture(BalloonGesture.Outline(page(line), smooth = false))
            }
            BalloonTool.CURVE -> {
                val reach = CLOSE_DP * density / scale
                val first = curve.firstOrNull()
                if (first != null && curve.size >= 3 && hypot(x - first.first, y - first.second) <= reach) {
                    onGesture(BalloonGesture.Outline(page(curve), smooth = true))
                    curve.clear()
                } else if (curve.lastOrNull()?.let { hypot(x - it.first, y - it.second) <= reach } != true) curve += currentX to currentY
            }
            BalloonTool.TAIL -> tailBalloon?.takeIf { !tap }?.let { id ->
                onGesture(BalloonGesture.Tail(id, page(FrameShapes.simplifyOpen(pen.corrected(stroke), SIMPLIFY_DP * density / scale))))
            }
            null -> Unit
        }
        stroke.clear()
        onChanged()
    }

    fun cancel() { dragging = false; stroke.clear(); onChanged() }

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
    fun reset() { curve.clear(); cancel() }

    fun draw(canvas: Canvas, scale: Float) {
        paint.strokeWidth = 1.5f * density / scale
        paint.pathEffect = DashPathEffect(floatArrayOf(6f * density / scale, 4f * density / scale), 0f)
        if (curve.isNotEmpty()) {
            path.reset(); path.moveTo(curve.first().first, curve.first().second)
            curve.drop(1).forEach { (px, py) -> path.lineTo(px, py) }
            canvas.drawPath(path, paint)
            curve.forEach { (px, py) -> val r = 3f * density / scale; canvas.drawRect(px - r, py - r, px + r, py + r, paint) }
        }
        if (dragging) when (tool) {
            BalloonTool.ELLIPSE -> ellipseBox().let { b -> canvas.drawOval(minOf(b[0], b[2]), minOf(b[1], b[3]), maxOf(b[0], b[2]), maxOf(b[1], b[3]), paint) }
            BalloonTool.PEN, BalloonTool.TAIL -> {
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
        controller.pageWidth = page.width
        controller.pageHeight = page.height
        controller.balloonAt = { x, y -> BalloonToolEdits.balloonAt(page, x, y)?.id }
        controller.onGesture = { gesture ->
            val elements = when (gesture) {
                is BalloonGesture.Tail -> page.elements.firstOrNull { it.id == gesture.balloonId }
                    ?.let { it as? app.inkloom.document.PageElement.Balloon }
                    ?.let { BalloonToolEdits.withTail(page, it, gesture.path, settings.balloonTool) }?.let(::listOf).orEmpty()
                else -> BalloonToolEdits.create(page, gesture, settings.balloonTool, drawingColor, view.secondaryInkColor, activeLayerId)
            }
            elements.forEach { bridge.value?.putElement?.invoke(PageCropTransform.unproject(it, page.crop)) }
        }
    }
}
