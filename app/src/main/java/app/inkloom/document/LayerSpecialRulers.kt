package app.inkloom.document

import kotlinx.serialization.Serializable
import java.util.UUID
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * One of CSP's special rulers, kept on a layer. Positions are page fractions; [spacing] is the gap
 * between its guide lines in page pixels. Only one special ruler snaps at a time ([snap]).
 */
@Serializable
data class SpecialRuler(
    val id: String = UUID.randomUUID().toString(),
    val mode: SpecialRulerMode,
    val centerX: Float = .5f,
    val centerY: Float = .5f,
    val angleDegrees: Float = 0f,
    val spacing: Float = 64f,
    /** Curve rulers: x, y of the reference curve's start, middle and end; empty is the default curve. */
    val curve: List<Float> = emptyList(),
    val snap: Boolean = true,
    /** Concentric rulers: width over height of the rings (1 is circles), before [angleDegrees] turns them. */
    val aspect: Float = 1f,
    /** Curve rulers: CSP's Curve joining the points of [curve]; null is the curve through start, middle and end. */
    val curveKind: app.inkloom.settings.PolylineCurve? = null,
) {
    /** As the canvas's snapping and drawing state. */
    fun state(editing: Boolean = false, assisted: Boolean = snap): SpecialRulerState =
        SpecialRulerState(mode, assisted, editing, centerX, centerY, angleDegrees, spacing, SpecialCurveRulers.unflatten(curve), aspect, curveKind).normalized()

    /** This ruler taking [state]'s placement. */
    fun placed(state: SpecialRulerState): SpecialRuler = state.normalized().let {
        copy(centerX = it.centerX, centerY = it.centerY, angleDegrees = it.angleDegrees, spacing = it.spacing, aspect = it.aspect,
            curve = if (mode in SpecialCurveRulers.CURVE_MODES) SpecialCurveRulers.flatten(it.curve) else curve)
    }

    /**
     * Points moved by [transform] (page fractions), as rulers move with their layer. The angle is in
     * pixels: [sourceAspect] and [targetAspect] are the width over height of the page before and after.
     */
    fun mapped(transform: (Float, Float) -> Pair<Float, Float>, sourceAspect: Float = 1f, targetAspect: Float = sourceAspect): SpecialRuler {
        val (cx, cy) = transform(centerX, centerY)
        val points = (if (mode in SpecialCurveRulers.CURVE_MODES) SpecialCurveRulers.flatten(state().curve) else emptyList())
            .chunked(2).flatMap { (x, y) -> transform(x, y).toList() }
        // The angle follows a point one step along it.
        val radians = Math.toRadians(angleDegrees.toDouble())
        val (ax, ay) = transform(centerX + cos(radians).toFloat() * .01f, centerY + sin(radians).toFloat() * .01f * sourceAspect)
        val angle = Math.toDegrees(atan2((ay - cy).toDouble(), ((ax - cx) * targetAspect).toDouble())).toFloat()
        return copy(centerX = cx, centerY = cy, angleDegrees = RulerGuideState.normalizeAngle(angle), curve = points)
    }

    companion object {
        fun create(mode: SpecialRulerMode): SpecialRuler {
            require(mode != SpecialRulerMode.NONE) { "Not a special ruler" }
            return SpecialRuler(mode = mode).let { it.placed(it.state()) }
        }
    }
}

/** CSP's Toggle special ruler snapping and the rule that only one special ruler snaps. */
object SpecialRulerSnap {
    /** [rulers] with [id] snapping and every other special ruler not. */
    fun only(rulers: Map<String, LayerRulers>, id: String?): Map<String, LayerRulers> = rulers.mapValues { (_, layer) ->
        if (layer.specials.none { it.snap || it.id == id }) layer
        else layer.copy(specials = layer.specials.map { it.copy(snap = it.id == id) })
    }

    /**
     * Toggle special ruler snapping: the snap moves to the next special ruler in [order]
     * (owner, ruler); after the last it goes back to the first. Returns only the layers that change.
     */
    fun next(order: List<Pair<String, SpecialRuler>>, rulers: Map<String, LayerRulers>): Map<String, LayerRulers> {
        if (order.isEmpty()) return emptyMap()
        val current = order.indexOfFirst { it.second.snap }
        val target = order[(current + 1) % order.size].second.id
        return only(rulers, target).filter { (layer, next) -> rulers[layer] != next }
    }
}

/**
 * The special ruler's handles: the centre moves it, the rotation handle turns it (all but Radial,
 * Concentric and Multiple curve), the scale handle sets the gap between its lines, or for curve
 * rulers the curve's size. Coordinates are view pixels; [unit] is view pixels per page pixel.
 */
object SpecialRulerTransforms {
    private const val ROTATION_REACH = 72f

    fun canRotate(mode: SpecialRulerMode) = mode !in setOf(SpecialRulerMode.RADIAL, SpecialRulerMode.MULTIPLE_CURVE, SpecialRulerMode.NONE)

    /** The rotation handle, [reach] view pixels out along the ruler's angle. */
    fun rotationHandle(state: SpecialRulerState, width: Float, height: Float, reach: Float = ROTATION_REACH): SpecialRulerPoint =
        SpecialRulers.rotationHandle(state, width, height, reach)

    /** The scale handle: across the ruler from the centre, at two gaps (curve rulers: at the curve's far end's distance). */
    fun scaleHandle(state: SpecialRulerState, width: Float, height: Float, unit: Float): SpecialRulerPoint {
        val radians = Math.toRadians(state.angleDegrees + 90.0)
        val distance = scaleDistance(state, width, height, unit)
        return SpecialRulerPoint(state.centerX * width + cos(radians).toFloat() * distance, state.centerY * height + sin(radians).toFloat() * distance)
    }

    private fun scaleDistance(state: SpecialRulerState, width: Float, height: Float, unit: Float): Float =
        if (state.mode in SpecialCurveRulers.CURVE_MODES) state.curve.maxOf { hypot((it.x - state.centerX) * width, (it.y - state.centerY) * height) }.coerceAtLeast(8f)
        else state.spacing * unit * 2f

    fun hit(state: SpecialRulerState, x: Float, y: Float, width: Float, height: Float, unit: Float, radius: Float,
            reach: Float = ROTATION_REACH): SpecialRulerHandle? {
        if (state.mode == SpecialRulerMode.NONE || width <= 0f || height <= 0f) return null
        if (state.mode in SpecialCurveRulers.CURVE_MODES) SpecialCurveRulers.hitHandle(state, x, y, width, height, radius)?.let { return it }
        if (hypot(x - state.centerX * width, y - state.centerY * height) <= radius) return SpecialRulerHandle.CENTER
        if (canRotate(state.mode)) rotationHandle(state, width, height, reach).let { if (hypot(x - it.x, y - it.y) <= radius) return SpecialRulerHandle.ROTATION }
        scaleHandle(state, width, height, unit).let { if (hypot(x - it.x, y - it.y) <= radius) return SpecialRulerHandle.SCALE }
        return null
    }

    /** [state] with [handle] dragged to (x, y). */
    fun move(state: SpecialRulerState, handle: SpecialRulerHandle, x: Float, y: Float, width: Float, height: Float, unit: Float): SpecialRulerState {
        if (width <= 0f || height <= 0f) return state
        val curveRuler = state.mode in SpecialCurveRulers.CURVE_MODES
        return when (handle) {
            SpecialRulerHandle.CENTER -> {
                // Parallel and multiple curves move with their centre; a radial curve's centre moves alone.
                val dx = x / width - state.centerX; val dy = y / height - state.centerY
                val curve = if (curveRuler && state.mode != SpecialRulerMode.RADIAL_CURVE) state.curve.map { SpecialRulerPoint(it.x + dx, it.y + dy) } else state.curve
                state.copy(centerX = x / width, centerY = y / height, curve = curve).normalized()
            }
            SpecialRulerHandle.ROTATION -> {
                val turned = SpecialRulers.moveHandle(state, handle, x, y, width, height)
                if (!curveRuler) turned else turned.copy(curve = transformCurve(state, width, height, turned.angleDegrees - state.angleDegrees, 1f)).normalized()
            }
            SpecialRulerHandle.SCALE -> {
                val distance = hypot(x - state.centerX * width, y - state.centerY * height)
                if (curveRuler) state.copy(curve = transformCurve(state, width, height, 0f, distance / scaleDistance(state, width, height, unit))).normalized()
                else state.copy(spacing = distance / 2f / unit.coerceAtLeast(1e-4f)).normalized()
            }
            else -> SpecialRulers.moveHandle(state, handle, x, y, width, height)
        }
    }

    /** [state] turned to [degrees], its curve with it. */
    fun withAngle(state: SpecialRulerState, degrees: Float, width: Float, height: Float): SpecialRulerState =
        state.copy(angleDegrees = degrees, curve = if (state.mode in SpecialCurveRulers.CURVE_MODES)
            transformCurve(state, width, height, degrees - state.angleDegrees, 1f) else state.curve).normalized()

    /** [state] with its centre at (x, y) page fractions. */
    fun withCenter(state: SpecialRulerState, x: Float, y: Float, width: Float, height: Float): SpecialRulerState =
        move(state, SpecialRulerHandle.CENTER, x * width, y * height, width, height, 1f)

    /** The reference curve turned by [degrees] and scaled by [factor] about the centre, in pixels so the page's shape does not skew it. */
    private fun transformCurve(state: SpecialRulerState, width: Float, height: Float, degrees: Float, factor: Float): List<SpecialRulerPoint> {
        val radians = Math.toRadians(degrees.toDouble())
        val c = cos(radians).toFloat(); val s = sin(radians).toFloat()
        val cx = state.centerX * width; val cy = state.centerY * height
        val scale = factor.takeIf { it.isFinite() && it > 0f } ?: 1f
        return state.curve.map { p ->
            val dx = (p.x * width - cx) * scale; val dy = (p.y * height - cy) * scale
            SpecialRulerPoint((cx + dx * c - dy * s) / width, (cy + dx * s + dy * c) / height)
        }
    }
}
