package app.inkloom.settings

import app.inkloom.document.RulerScale
import app.inkloom.document.RulerScaleUnit
import app.inkloom.document.SpecialRulerMode
import kotlinx.serialization.Serializable

/** CSP's Create special ruler kinds, as the Special ruler sub tool lists them. */
@Serializable
enum class SpecialRulerKind(val mode: SpecialRulerMode?) {
    PARALLEL(SpecialRulerMode.PARALLEL), PARALLEL_CURVE(SpecialRulerMode.PARALLEL_CURVE), MULTIPLE_CURVE(SpecialRulerMode.MULTIPLE_CURVE),
    RADIAL(SpecialRulerMode.RADIAL), RADIAL_CURVE(SpecialRulerMode.RADIAL_CURVE), CONCENTRIC(SpecialRulerMode.CONCENTRIC), GUIDE(null)
}

/**
 * The Ruler tool's Create ruler, Create special ruler and Create symmetrical ruler settings, with
 * CSP's defaults: rulers on the editing layer, no scale (millimetres, four divisions when shown),
 * parallel special rulers with their angle stepped only when asked, two mirrored symmetry lines.
 */
@Serializable
data class RulerToolExtras(
    /** Sub tools (RulerToolMode names) whose Create at editing layer is off: each ruler gets a new layer. */
    val newLayerModes: Set<String> = emptySet(),
    val scale: Boolean = false,
    val scaleUnit: RulerScaleUnit = RulerScaleUnit.MM,
    val divisions: Int = 4,
    val special: SpecialRulerKind = SpecialRulerKind.PARALLEL,
    /** CSP's SpecialRulerLockAngle and its step. */
    val specialSnapAngle: Boolean = false,
    val specialAngleStep: Float = 45f,
    val symmetryLines: Int = 2,
    val lineSymmetry: Boolean = true,
    val symmetrySnapAngle: Boolean = false,
    val symmetryAngleStep: Float = 45f,
    /** Concentric circle: Keep aspect ratio with its Width (W) and Height (H), and Adjust angle after fixed. */
    val concentricKeepAspect: Boolean = false,
    val concentricWidth: Float = 1f,
    val concentricHeight: Float = 1f,
    val concentricAdjustAngle: Boolean = true,
    /** CSP's Curve for the parallel, multiple and radial curve rulers (SpecialRulerCurveKind, default spline). */
    val specialCurve: PolylineCurve = PolylineCurve.SPLINE,
    /** Add/delete control points while drawing a curve ruler: a tap on a placed point removes it, a tap on the line adds one. */
    val specialAddDeletePoints: Boolean = true,
) {
    fun normalized(): RulerToolExtras = copy(
        divisions = divisions.coerceIn(RulerScale.MIN_DIVISIONS, RulerScale.MAX_DIVISIONS),
        specialAngleStep = specialAngleStep.takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 45f,
        symmetryLines = symmetryLines.coerceIn(2, 32),
        symmetryAngleStep = symmetryAngleStep.takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 45f,
        concentricWidth = concentricWidth.takeIf(Float::isFinite)?.coerceIn(RATIO_RANGE) ?: 1f,
        concentricHeight = concentricHeight.takeIf(Float::isFinite)?.coerceIn(RATIO_RANGE) ?: 1f,
    )

    companion object {
        /** Concentric circle Width (W) and Height (H). */
        val RATIO_RANGE = .1f..10f
    }

    /** The scale a new ruler carries, or null when Scale is off. */
    val newScale: RulerScale? get() = if (scale) RulerScale(scaleUnit, divisions).normalized() else null

    /** CSP's Line symmetry needs an even number of lines. */
    val mirrored: Boolean get() = lineSymmetry && symmetryLines % 2 == 0

    fun createsAtEditingLayer(mode: String): Boolean = mode !in newLayerModes
}
