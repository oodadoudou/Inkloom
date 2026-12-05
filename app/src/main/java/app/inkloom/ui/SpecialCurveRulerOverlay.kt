package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import app.inkloom.document.SpecialCurveRulers
import app.inkloom.document.SpecialRulerMode
import app.inkloom.document.SpecialRulerPoint
import app.inkloom.document.SpecialRulerState

/** Draws a curve ruler's family of guide curves and, while editing, its curve and centre handles. */
internal fun drawSpecialCurveRuler(
    canvas: Canvas,
    state: SpecialRulerState,
    width: Float,
    height: Float,
    spacingPx: Float,
    guidePaint: Paint,
    handlePaint: Paint,
    handleRadius: Float,
) {
    SpecialCurveRulers.guideFamily(state, width, height, spacingPx).forEach { canvas.drawPath(polylinePath(it), guidePaint) }
    if (!state.editing) return
    val reference = SpecialCurveRulers.reference(state.curve, width, height, state.curveKind)
    val width0 = guidePaint.strokeWidth
    guidePaint.strokeWidth = width0 * 2f
    canvas.drawPath(polylinePath(reference), guidePaint)
    guidePaint.strokeWidth = width0
    val handles = state.curve.map { SpecialRulerPoint(it.x * width, it.y * height) } +
        listOfNotNull(SpecialRulerPoint(state.centerX * width, state.centerY * height).takeIf { state.mode == SpecialRulerMode.RADIAL_CURVE })
    handles.forEach { point ->
        canvas.drawCircle(point.x, point.y, handleRadius, handlePaint)
        canvas.drawCircle(point.x, point.y, handleRadius, guidePaint)
    }
}

private fun polylinePath(points: List<SpecialRulerPoint>) = Path().apply {
    points.firstOrNull()?.let { moveTo(it.x, it.y) }
    points.drop(1).forEach { lineTo(it.x, it.y) }
}
