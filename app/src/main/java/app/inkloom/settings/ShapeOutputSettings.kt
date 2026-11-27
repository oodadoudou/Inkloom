package app.inkloom.settings

import app.inkloom.document.FigureKind
import app.inkloom.document.ShapeOutput
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The shape tool's output in a canvas or pixel file ([picture]) or in a notebook. */
fun AppSettings.shapeOutput(picture: Boolean): ShapeOutput = if (picture) pictureShapeOutput else notebookShapeOutput

fun AppSettings.withShapeOutput(picture: Boolean, output: ShapeOutput): AppSettings =
    if (picture) copy(pictureShapeOutput = output) else copy(notebookShapeOutput = output)

/** The figure the shape tool paints with the brush, or null when it makes shape objects. */
fun AppSettings.brushFigure(picture: Boolean): FigureKind? = figureKind.takeIf { shapeOutput(picture) == ShapeOutput.BRUSH }

/** CSP's Line/Fill: the outline with the brush, the inside in the main colour, or both. */
@Serializable
enum class FigureLineFill { LINE, FILL, BOTH }

/** CSP's Aspect type: free, a fixed ratio, or a fixed size. */
@Serializable
enum class FigureAspect { FREE, RATIO, SIZE }

/** CSP's Figure Tool property for Direct draw. */
@Serializable
data class FigureOptions(
    val lineFill: FigureLineFill = FigureLineFill.LINE,
    /** Roundness of corner, 0..1 of each corner's shorter side; 0 is square corners. */
    val cornerRoundness: Float = 0f,
    val startFromCenter: Boolean = false,
    val aspect: FigureAspect = FigureAspect.FREE,
    /** The ratio's width and height, or the size in surface pixels. */
    val aspectWidth: Float = 1f,
    val aspectHeight: Float = 1f,
    /** Adjust angle after fixed: after the pen lifts, a second drag turns the figure. */
    val adjustAngle: Boolean = false,
    /** The angle the turn snaps to, in degrees; 0 turns freely. */
    val snapAngleDegrees: Float = 0f,
) {
    /** The same options with every value in its range. */
    fun normalized(): FigureOptions = copy(
        cornerRoundness = cornerRoundness.finiteOr(0f).coerceIn(0f, 1f),
        aspectWidth = aspectWidth.finiteOr(1f).coerceIn(MINIMUM_ASPECT, MAXIMUM_ASPECT),
        aspectHeight = aspectHeight.finiteOr(1f).coerceIn(MINIMUM_ASPECT, MAXIMUM_ASPECT),
        snapAngleDegrees = snapAngleDegrees.finiteOr(0f).coerceIn(0f, 90f),
    )

    companion object {
        const val MINIMUM_ASPECT = 1f
        const val MAXIMUM_ASPECT = 4000f
        private fun Float.finiteOr(fallback: Float) = if (isFinite()) this else fallback
    }
}

/** Figure options as one stored text, for preferences and the settings backup. */
object FigureOptionsCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(options: FigureOptions): String = json.encodeToString(FigureOptions.serializer(), options.normalized())

    fun decode(text: String?): FigureOptions = text?.takeIf(String::isNotBlank)
        ?.let { runCatching { json.decodeFromString(FigureOptions.serializer(), it) }.getOrNull() }
        ?.normalized() ?: FigureOptions()
}
