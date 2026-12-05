package app.inkloom.ui

import app.inkloom.engine.v5.coordinates.DocumentPoint
import app.inkloom.document.StrokeCorrection
import app.inkloom.document.StrokePoint
import app.inkloom.document.StrokeSteadier
import app.inkloom.engine.v5.selection.CanonicalLassoContour
import app.inkloom.settings.StrokeInput
import app.inkloom.settings.StrokeInputTool
import app.inkloom.settings.strokeInput

/**
 * One pen stroke of a tool that is not a brush, through that tool's Stabilization while it is drawn
 * and its Post correction when it is done. The settings are read when the stroke begins.
 */
internal class PenStrokeInput(private var tool: StrokeInputTool) {
    private var input: StrokeInput = StrokeInput.defaultFor(tool)
    private var steadier: StrokeSteadier? = null
    private var pxPerUnit = 1f
    private var viewScale = 1f

    /** CSP's Magnetic lasso for this stroke: moves a steadied point onto line art within a reach in screen pixels. */
    private var magnet: LassoMagnetSnap? = null

    /** A new stroke for [tool], whose points are [pxPerUnit] screen pixels a unit at [viewScale]. */
    fun begin(pxPerUnit: Float, viewScale: Float, tool: StrokeInputTool = this.tool, magnet: LassoMagnetSnap? = null) {
        this.magnet = magnet
        this.tool = tool
        this.pxPerUnit = pxPerUnit.takeIf { it > 0f && it.isFinite() } ?: 1f
        this.viewScale = viewScale.takeIf { it > 0f && it.isFinite() } ?: 1f
        input = ActiveCanvasPreferences.value.strokeInput(tool)
        steadier = StrokeSteadier(input.stabilization, input.stabilizationBySpeed, this.pxPerUnit)
    }

    /** The pen's point where the steadied line draws it. */
    fun steady(x: Float, y: Float): Pair<Float, Float> {
        val (sx, sy) = steadier?.next(x, y) ?: (x to y)
        val pull = magnet ?: return sx to sy
        return pull.magnet.snap(sx, sy, pull.reachPx / pxPerUnit)
    }

    fun steady(point: StrokePoint): StrokePoint = steady(point.x, point.y).let { (x, y) -> point.copy(x = x, y = y) }

    /** [xy] (x, y pairs) after Post correction. */
    fun corrected(xy: FloatArray, closed: Boolean = false): FloatArray =
        StrokeCorrection.corrected(xy, input, pxPerUnit, viewScale, steadier?.meanStepPx ?: 0f, closed)

    fun corrected(points: List<Pair<Float, Float>>, closed: Boolean = false): List<Pair<Float, Float>> {
        if (!input.postCorrection) return points
        val out = corrected(FloatArray(points.size * 2) { if (it % 2 == 0) points[it / 2].first else points[it / 2].second }, closed)
        return List(out.size / 2) { out[it * 2] to out[it * 2 + 1] }
    }

    /** [points] replaced by their Post corrected line, pressure and time kept by position. */
    fun correct(points: MutableList<StrokePoint>) {
        if (!input.postCorrection || points.size < 3) return
        val out = corrected(FloatArray(points.size * 2) { if (it % 2 == 0) points[it / 2].x else points[it / 2].y })
        val next = List(out.size / 2) { i -> points[(i * (points.size - 1)) / (out.size / 2 - 1).coerceAtLeast(1)].copy(x = out[i * 2], y = out[i * 2 + 1]) }
        points.clear(); points.addAll(next)
    }

    /** A finished lasso [contour], in page pixels shown at [pxPerPagePixel] screen pixels each, after Post correction. */
    fun corrected(contour: CanonicalLassoContour, pxPerPagePixel: Float): CanonicalLassoContour {
        if (!input.postCorrection || contour.points.size < 3) return contour
        val xy = FloatArray(contour.points.size * 2) { if (it % 2 == 0) contour.points[it / 2].x else contour.points[it / 2].y }
        val out = StrokeCorrection.corrected(xy, input, pxPerPagePixel, viewScale, steadier?.meanStepPx ?: 0f, closed = true)
        return contour.copy(points = List(out.size / 2) { DocumentPoint(out[it * 2], out[it * 2 + 1]) })
    }
}
