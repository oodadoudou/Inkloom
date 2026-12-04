package app.inkloom.settings

import app.inkloom.document.FrameDivision
import app.inkloom.document.LayerExpressionMode
import kotlinx.serialization.Serializable

/** CSP's Create frame How to add: a new frame border folder for each frame, or the selected folder. */
@Serializable
enum class FrameInsert { NEW_FOLDER, SELECTED_FOLDER }

/** CSP's Cut border Shape of division. */
@Serializable
enum class FrameCutShape { STRAIGHT, POLYLINE, SPLINE }

/** The expression colour of the raster layer a new frame border folder gets. */
@Serializable
enum class FrameRasterColor(val mode: LayerExpressionMode?) { COLOR(null), GRAY(LayerExpressionMode.GRAY), MONOCHROME(LayerExpressionMode.MONOCHROME) }

/**
 * The frame border tools' Create frame and Cut border settings, with CSP's defaults: frames drawn
 * with a border, each in a new folder with a raster layer and a white fill layer; divisions along
 * a straight line, the Divide frame folder sub tool duplicating the folder's layers.
 */
@Serializable
data class FrameToolExtras(
    val drawBorder: Boolean = true,
    /** The border's Brush size in page pixels. */
    val borderWidth: Float = 6f,
    val insert: FrameInsert = FrameInsert.NEW_FOLDER,
    val rasterLayer: Boolean = true,
    val rasterColor: FrameRasterColor = FrameRasterColor.COLOR,
    val fillLayer: Boolean = true,
    val cutShape: FrameCutShape = FrameCutShape.STRAIGHT,
    val cutSnapAngle: Boolean = false,
    val cutAngleStep: Float = 45f,
    /** The Divide frame folder sub tool's Dividing method (Divide frame border keeps the app's own). */
    val folderDivision: FrameDivision = FrameDivision.FOLDERS_DUPLICATE,
    /** Space of frame border in Preferences: divide with the gutters set under Preferences > Layer/Frame. */
    val usePreferenceGap: Boolean = false,
    /** The gap of polyline and spline divisions, page pixels. */
    val cutGap: Float = 20f,
) {
    fun normalized(): FrameToolExtras = copy(
        borderWidth = borderWidth.takeIf(Float::isFinite)?.coerceIn(.5f, MAX_WIDTH) ?: 6f,
        cutAngleStep = cutAngleStep.takeIf(Float::isFinite)?.coerceIn(1f, 90f) ?: 45f,
        cutGap = cutGap.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GAP) ?: 20f,
    )

    companion object {
        const val MAX_WIDTH = 60f
        const val MAX_GAP = 500f
    }
}
