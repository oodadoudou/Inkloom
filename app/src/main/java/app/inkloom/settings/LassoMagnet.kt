package app.inkloom.settings

import app.inkloom.document.FillSubTool
import kotlinx.serialization.Serializable

/**
 * CSP's Magnet settings: what the magnet pulls onto line art, the line drawn with the pen (Freehand),
 * the straight joins between contacts and taps (Polyline), or both (All).
 */
@Serializable
enum class LassoMagnetTarget { ALL, FREEHAND, POLYLINE;
    val freehand: Boolean get() = this != POLYLINE
    val polyline: Boolean get() = this != FREEHAND
}

/** The lasso-drawn tools that keep their own CSP Lasso settings. */
@Serializable
enum class LassoMagnetTool { LASSO, MAGNETIC_LASSO, LASSO_FILL, ENCLOSE_FILL }

/**
 * CSP's Lasso category: Magnetic lasso (SelectUseSnap) with its strength (SelectSnapSize: the higher,
 * the farther a line it snaps to) and Snap to vector paths (SelectSnapToVectorCenter).
 */
@Serializable
data class LassoMagnet(val on: Boolean = false, val strength: Float = DEFAULT_STRENGTH, val vectorPaths: Boolean = false,
    val target: LassoMagnetTarget = LassoMagnetTarget.ALL) {
    fun normalized(): LassoMagnet = copy(strength = strength.coerceIn(0f, MAX_STRENGTH))

    /** How far from the pen a line is still caught, in screen pixels. CSP's scale of the value is not measured. */
    val reachPx: Float get() = strength.coerceIn(0f, MAX_STRENGTH) / STRENGTH_PER_PX

    companion object {
        const val DEFAULT_STRENGTH = 200f
        const val MAX_STRENGTH = 1000f
        private const val STRENGTH_PER_PX = 10f

        /** CSP's initial settings: only the Magnetic lasso sub tool starts with the magnet on. */
        fun defaultFor(tool: LassoMagnetTool): LassoMagnet =
            if (tool == LassoMagnetTool.MAGNETIC_LASSO) LassoMagnet(on = true, vectorPaths = true) else LassoMagnet()

        /** The Lasso settings a fill sub tool draws with, or null for one that is not drawn as a lasso. */
        fun toolFor(fill: FillSubTool): LassoMagnetTool? = when (fill) {
            FillSubTool.LASSO_FILL, FillSubTool.LASSO_ERASE, FillSubTool.LASSO_EDGE -> LassoMagnetTool.LASSO_FILL
            FillSubTool.ENCLOSE_AND_FILL, FillSubTool.ENCLOSE_AND_ERASE -> LassoMagnetTool.ENCLOSE_FILL
            else -> null
        }
    }
}

fun CanvasPreferences.lassoMagnet(tool: LassoMagnetTool): LassoMagnet = lassoMagnets[tool] ?: LassoMagnet.defaultFor(tool)

fun CanvasPreferences.withLassoMagnet(tool: LassoMagnetTool, magnet: LassoMagnet): CanvasPreferences =
    copy(lassoMagnets = lassoMagnets + (tool to magnet.normalized()))
