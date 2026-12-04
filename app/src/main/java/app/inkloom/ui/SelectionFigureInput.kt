package app.inkloom.ui

import app.inkloom.document.FigureGeometry
import app.inkloom.document.FigureInputGeometry
import app.inkloom.document.FigureKind
import app.inkloom.document.StrokePoint
import app.inkloom.document.LassoGeometry
import app.inkloom.settings.FigureInputTool
import app.inkloom.settings.FigureOptions
import app.inkloom.settings.SelectionShape
import app.inkloom.settings.figureInput

/**
 * The selection marquee and polyline under their Figure, Shape operation and Continuous curve
 * settings (CSP's Rectangle, Ellipse and Polyline selection). Points are page fractions on a
 * [pageWidth] × [pageHeight] pixel page.
 */
internal object SelectionFigureInput {
    private fun options(tool: FigureInputTool): FigureOptions = ActiveCanvasPreferences.value.figureInput(tool)

    /** The rectangle or ellipse a drag through [points] (first to last) selects. */
    fun marquee(shape: SelectionShape, points: List<StrokePoint>, pageWidth: Float, pageHeight: Float,
                o: FigureOptions = options(FigureInputTool.SELECTION_MARQUEE)): List<StrokePoint> {
        if (points.size < 2) return emptyList()
        val first = points.first(); val last = points.last()
        val b = FigureInputGeometry.box(first.x, first.y, last.x, last.y, o, 1f / pageWidth.coerceAtLeast(1f), 1f / pageHeight.coerceAtLeast(1f))
        val a = StrokePoint(b[0].coerceIn(0f, 1f), b[1].coerceIn(0f, 1f))
        val z = StrokePoint(b[2].coerceIn(0f, 1f), b[3].coerceIn(0f, 1f))
        if (shape == SelectionShape.ELLIPSE) return LassoGeometry.ellipse(StrokePoint(b[0], b[1]), StrokePoint(b[2], b[3])).map(::clamped)
        val rounded = if (o.cornerByLength) o.cornerLength > 0f else o.cornerRoundness > 0f
        if (!rounded) return LassoGeometry.rectangle(a, z)
        // Roundness of corner, worked out in page pixels so the corners stay round on a long page.
        val outline = FigureGeometry.dragged(FigureKind.RECTANGLE, a.x * pageWidth, a.y * pageHeight, z.x * pageWidth, z.y * pageHeight,
            roundness = o.cornerRoundness, cornerLength = o.cornerLength.takeIf { o.cornerByLength })
        return List(outline.size / 2) { StrokePoint(outline[it * 2] / pageWidth, outline[it * 2 + 1] / pageHeight) }
    }

    /** Where the pen at [point] puts the next polyline corner after [last], under Snap angle. */
    fun snapped(last: StrokePoint?, point: StrokePoint, pageWidth: Float, pageHeight: Float,
                o: FigureOptions = options(FigureInputTool.SELECTION_POLYLINE)): StrokePoint {
        last ?: return point
        val (x, y) = FigureInputGeometry.lineEnd(last.x, last.y, point.x, point.y, o, 1f / pageWidth.coerceAtLeast(1f), 1f / pageHeight.coerceAtLeast(1f))
        return clamped(StrokePoint(x, y))
    }

    /** The polyline selection's outline through [corners], joined by its Curve. */
    fun polyline(corners: List<StrokePoint>, pageWidth: Float, pageHeight: Float, closed: Boolean = false,
                 o: FigureOptions = options(FigureInputTool.SELECTION_POLYLINE)): List<StrokePoint> {
        if (corners.size < 2 || o.curve == app.inkloom.settings.PolylineCurve.STRAIGHT) return corners
        val points = FloatArray(corners.size * 2) { if (it % 2 == 0) corners[it / 2].x * pageWidth else corners[it / 2].y * pageHeight }
        val line = FigureInputGeometry.joined(points, o.curve, closed)
        return List(line.size / 2) { clamped(StrokePoint(line[it * 2] / pageWidth, line[it * 2 + 1] / pageHeight)) }
    }

    /** Remove dust's and Select dust's area dragged from (x0, y0) to (x1, y1): left, top, right, bottom page fractions. */
    fun dustBox(x0: Float, y0: Float, x1: Float, y1: Float, pageWidth: Float, pageHeight: Float,
                o: FigureOptions = options(FigureInputTool.DUST)): FloatArray {
        val b = FigureInputGeometry.box(x0, y0, x1, y1, o, 1f / pageWidth.coerceAtLeast(1f), 1f / pageHeight.coerceAtLeast(1f))
        return floatArrayOf(minOf(b[0], b[2]).coerceIn(0f, 1f), minOf(b[1], b[3]).coerceIn(0f, 1f), maxOf(b[0], b[2]).coerceIn(0f, 1f), maxOf(b[1], b[3]).coerceIn(0f, 1f))
    }

    private fun clamped(p: StrokePoint) = StrokePoint(p.x.coerceIn(0f, 1f), p.y.coerceIn(0f, 1f))
}
