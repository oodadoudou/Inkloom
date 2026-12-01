package app.inkloom.color

import app.inkloom.document.AdjustmentCurvePoint
import app.inkloom.engine.v5.composite.PreparedToneCurve

/** CSP's Tonal correction for a CMYK preview: each ink's tone curve as a 256-entry table. */
internal object CmykToneCurves {
    /** The identity curve a channel starts with. */
    val IDENTITY: List<AdjustmentCurvePoint> = listOf(AdjustmentCurvePoint(0f, 0f), AdjustmentCurvePoint(1f, 1f))

    /** Ink 0–255 in, ink 0–255 out. */
    fun table(points: List<AdjustmentCurvePoint>): IntArray {
        val curve = PreparedToneCurve(points)
        return IntArray(256) { (curve.sample(it / 255f).coerceIn(0f, 1f) * 255f + .5f).toInt() }
    }

    /** Null when every channel is the identity, so the preview needs no ink pass. */
    fun normalized(curves: List<List<AdjustmentCurvePoint>>?): List<List<AdjustmentCurvePoint>>? =
        curves?.takeIf { it.size == 4 && it.any { points -> !table(points).withIndex().all { (i, v) -> v == i } } }
}
