package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import app.inkloom.document.FigureGeometry
import app.inkloom.document.RulerGeometry
import app.inkloom.document.RulerPathKind
import app.inkloom.document.RulerScale
import app.inkloom.document.RulerShape
import app.inkloom.document.SpecialRuler
import app.inkloom.document.SymmetryGuideState
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.PolylineCurve
import app.inkloom.settings.RulerToolExtras
import app.inkloom.settings.SpecialRulerKind
import kotlin.math.atan2
import kotlin.math.hypot

/** What the Ruler tool's Create settings make of a gesture: scaled rulers, special rulers, the symmetrical ruler. */
internal object RulerCreation {
    val extras: RulerToolExtras get() = ActiveCanvasPreferences.value.rulerTool.normalized()

    /** [shape] carrying [scale] (CSP's Scale at creation). */
    fun scaled(shape: RulerShape, scale: RulerScale?): RulerShape = when (shape) {
        is RulerShape.Straight -> shape.copy(scale = scale)
        is RulerShape.Path -> shape.copy(scale = scale)
        is RulerShape.Guide -> shape
    }

    /** The curve ruler's path kind for the Curve chosen: spline, quadratic or cubic Bezier. */
    fun curveKind(curve: PolylineCurve): RulerPathKind = when (curve) {
        PolylineCurve.QUADRATIC -> RulerPathKind.QUADRATIC
        PolylineCurve.CUBIC -> RulerPathKind.CUBIC
        else -> RulerPathKind.CURVE
    }

    /** A rectangle or polygon ruler with Roundness of corner, in visible-page fractions. */
    fun rounded(shape: RulerShape.Path, options: FigureOptions, width: Float, height: Float): RulerShape.Path {
        if (shape.kind != RulerPathKind.RECTANGLE && shape.kind != RulerPathKind.POLYGON) return shape
        if (if (options.cornerByLength) options.cornerLength <= 0f else options.cornerRoundness <= 0f) return shape
        val px = FloatArray(shape.points.size) { i -> shape.points[i] * if (i % 2 == 0) width else height }
        val round = FigureGeometry.rounded(px, options.cornerRoundness, if (options.cornerByLength) options.cornerLength else null)
        return shape.copy(points = round.mapIndexed { i, v -> v / if (i % 2 == 0) width else height })
    }

    private fun angle(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, height: Float, step: Float?): Float {
        val degrees = Math.toDegrees(atan2(((y1 - y0) * height).toDouble(), ((x1 - x0) * width).toDouble())).toFloat()
        return if (step == null || step <= 0f) degrees else Math.round(degrees / step) * step
    }

    /**
     * The special ruler of [kind] a drag from ([x0], [y0]) to ([x1], [y1]) makes (visible-page fractions):
     * the drag sets the parallel ruler's direction, the centre of radial and concentric rulers, and the
     * reference curve's ends; Guide gives a guide line instead.
     */
    fun special(kind: SpecialRulerKind, x0: Float, y0: Float, x1: Float, y1: Float, width: Float, height: Float, step: Float?): Any {
        val mode = kind.mode ?: run {
            val vertical = kotlin.math.abs((y1 - y0) * height) > kotlin.math.abs((x1 - x0) * width)
            return RulerShape.Guide(vertical = vertical, position = if (vertical) x1 else y1)
        }
        val curveRuler = mode in app.inkloom.document.SpecialCurveRulers.CURVE_MODES
        // A drag gives the curve's ends with evenly spaced points between them (a cubic Bezier needs two).
        val between = if (extras.specialCurve == PolylineCurve.CUBIC) listOf(1f / 3f, 2f / 3f) else listOf(.5f)
        val curve = if (curveRuler) listOf(x0, y0) + between.flatMap { t -> listOf(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t) } + listOf(x1, y1) else emptyList()
        if (mode == app.inkloom.document.SpecialRulerMode.CONCENTRIC) return concentric(x0, y0, x1, y1, width, height)
        val ruler = SpecialRuler(mode = mode, centerX = x0, centerY = y0, angleDegrees = angle(x0, y0, x1, y1, width, height, step), curve = curve,
            curveKind = extras.specialCurve.takeIf { curveRuler })
        return ruler.placed(ruler.state())
    }

    /** Whether the special ruler chosen is placed point by point (the curve rulers). */
    fun placesCurve(e: RulerToolExtras): Boolean = e.special.mode in app.inkloom.document.SpecialCurveRulers.CURVE_MODES

    /** The special curve ruler through tapped [points] (x, y visible-page fractions), joined by its Curve; null with fewer than two. */
    fun specialCurve(e: RulerToolExtras, points: List<Float>): SpecialRuler? {
        val mode = e.special.mode?.takeIf { it in app.inkloom.document.SpecialCurveRulers.CURVE_MODES } ?: return null
        // A Bezier curve needs one whole segment (anchor, control points, anchor), or it would neither snap nor show.
        val fewest = when (e.specialCurve) { app.inkloom.settings.PolylineCurve.QUADRATIC -> 3; app.inkloom.settings.PolylineCurve.CUBIC -> 4; else -> 2 }
        if (points.size < fewest * 2) return null
        val ruler = SpecialRuler(mode = mode, centerX = points[0], centerY = points[1], curve = points, curveKind = e.specialCurve)
        return ruler.placed(ruler.state())
    }

    /**
     * The concentric circle ruler a drag from its centre makes: rings shaped as the drag's box, or as
     * Width (W) to Height (H) with Keep aspect ratio.
     */
    fun concentric(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, height: Float, e: RulerToolExtras = extras): SpecialRuler {
        val dx = kotlin.math.abs((x1 - x0) * width); val dy = kotlin.math.abs((y1 - y0) * height)
        val aspect = if (e.concentricKeepAspect) e.concentricWidth / e.concentricHeight else if (dx < 1f || dy < 1f) 1f else dx / dy
        val ruler = SpecialRuler(mode = app.inkloom.document.SpecialRulerMode.CONCENTRIC, centerX = x0, centerY = y0, aspect = aspect)
        return ruler.placed(ruler.state())
    }

    /** The ring a concentric drag drew, as an outline to turn with Adjust angle after fixed (view pixels → visible-page fractions). */
    fun concentricOutline(ruler: SpecialRuler, x1: Float, y1: Float, width: Float, height: Float): RulerShape.Path {
        val cx = ruler.centerX * width; val cy = ruler.centerY * height
        val ry = maxOf(kotlin.math.abs(y1 * height - cy), kotlin.math.abs(x1 * width - cx) / ruler.aspect, 4f)
        val rx = ry * ruler.aspect
        return RulerGeometry.figure(RulerPathKind.ELLIPSE, (cx - rx) / width, (cy - ry) / height, (cx + rx) / width, (cy + ry) / height, width, height, 6)
    }

    /** The symmetrical ruler a drag makes: its centre where the drag began, its axis along it. */
    fun symmetry(x0: Float, y0: Float, x1: Float, y1: Float, width: Float, height: Float, extras: RulerToolExtras): SymmetryGuideState =
        SymmetryGuideState(x0, y0, angle(x0, y0, x1, y1, width, height, extras.symmetryAngleStep.takeIf { extras.symmetrySnapAngle }),
            extras.symmetryLines, rotationOnly = !extras.mirrored).normalized()
}

/** CSP's Adjust angle after fixed for figure rulers: after the drag, drags turn the ruler about its centre and a tap fixes it. */
internal class RulerTurn {
    var shape: RulerShape.Path? = null
        private set
    private var angle = 0f
    private var base = 0f
    private var start = 0f

    val degrees: Float get() = Math.toDegrees(angle.toDouble()).toFloat()

    fun begin(shape: RulerShape.Path) { this.shape = shape; angle = 0f }
    fun clear() { shape = null; angle = 0f }

    private fun center(width: Float, height: Float): Pair<Float, Float> {
        val p = shape?.points ?: return 0f to 0f
        val n = p.size / 2
        return (0 until n).sumOf { p[it * 2].toDouble() }.toFloat() / n * width to (0 until n).sumOf { p[it * 2 + 1].toDouble() }.toFloat() / n * height
    }

    fun press(x: Float, y: Float, width: Float, height: Float) {
        val (cx, cy) = center(width, height)
        start = atan2(y - cy, x - cx); base = angle
    }

    fun drag(x: Float, y: Float, width: Float, height: Float, stepDegrees: Float) {
        val (cx, cy) = center(width, height)
        if (hypot(x - cx, y - cy) < 1f) return
        angle = FigureGeometry.snapAngle(base + atan2(y - cy, x - cx) - start, stepDegrees)
    }

    /** The ruler as turned so far. */
    fun current(width: Float, height: Float): RulerShape.Path? {
        val s = shape ?: return null
        val (cx, cy) = center(width, height)
        val px = FloatArray(s.points.size) { i -> s.points[i] * if (i % 2 == 0) width else height }
        val turned = FigureGeometry.rotated(px, cx, cy, angle)
        return s.copy(points = turned.mapIndexed { i, v -> v / if (i % 2 == 0) width else height })
    }
}

/** CSP's ruler Scale drawn as marks along the ruler, on its left side. */
internal object RulerScaleDrawing {
    /** [unit] is one density pixel on screen; [pageWidth] and [dpi] measure the ruler in page units. */
    fun draw(canvas: Canvas, shape: RulerShape, width: Float, height: Float, pageWidth: Float, dpi: Float, paint: Paint, unit: Float) {
        val scale = when (shape) { is RulerShape.Straight -> shape.scale; is RulerShape.Path -> shape.scale; else -> null } ?: return
        val line = RulerGeometry.polyline(shape, width, height)
        val toPage = pageWidth.coerceAtLeast(1f) / width.coerceAtLeast(1f)
        val segments = line.size / 2 - 1
        if (segments < 1) return
        val lengths = FloatArray(segments) { hypot(line[it * 2 + 2] - line[it * 2], line[it * 2 + 3] - line[it * 2 + 1]) }
        val total = lengths.sum()
        var segment = 0; var before = 0f
        scale.ticks(total * toPage, dpi).forEach { tick ->
            val at = tick.at / toPage
            while (segment < segments - 1 && before + lengths[segment] < at) { before += lengths[segment]; segment++ }
            val len = lengths[segment].coerceAtLeast(1e-3f)
            val t = ((at - before) / len).coerceIn(0f, 1f)
            val ax = line[segment * 2]; val ay = line[segment * 2 + 1]
            val dx = (line[segment * 2 + 2] - ax) / len; val dy = (line[segment * 2 + 3] - ay) / len
            val x = ax + dx * len * t; val y = ay + dy * len * t
            val mark = (if (tick.major) MAJOR_DP else MINOR_DP) * unit
            canvas.drawLine(x, y, x + dy * mark, y - dx * mark, paint)
        }
    }

    private const val MAJOR_DP = 9f
    private const val MINOR_DP = 4.5f
}

/** Tells the app that the next symmetry guide change comes from the Symmetrical ruler sub tool, which also turns the ruler on. */
internal object SymmetryRulerHook {
    @Volatile var placing = false
    fun take(): Boolean = placing.also { placing = false }
}
