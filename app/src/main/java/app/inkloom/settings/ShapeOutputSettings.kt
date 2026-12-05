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

/** CSP's Line color and Fill color: the main or sub drawing colour, or a colour of its own. */
@Serializable
enum class FigureColorSource { MAIN, SUB, USER }

/** CSP's Aspect type: free, a fixed ratio, or a fixed size. */
@Serializable
enum class FigureAspect { FREE, RATIO, SIZE }

/** CSP's Continuous curve > Curve: how the placed points are joined. */
@Serializable
enum class PolylineCurve { STRAIGHT, SPLINE, QUADRATIC, CUBIC }

/**
 * CSP's Figure, Shape operation and Continuous curve settings. The Figure tool keeps one set; the
 * selection marquee and polyline, frames, balloons, rulers and Remove dust each keep their own
 * ([FigureInputTool]).
 */
@Serializable
data class FigureOptions(
    val lineFill: FigureLineFill = FigureLineFill.LINE,
    /** Roundness of corner, 0..1 of each corner's shorter side; 0 is square corners. */
    val cornerRoundness: Float = 0f,
    val startFromCenter: Boolean = false,
    val aspect: FigureAspect = FigureAspect.FREE,
    /** The kind Aspect type had when it was last on (Ratio or Size), to turn back on as. */
    val aspectKind: FigureAspect = FigureAspect.RATIO,
    /** The ratio's width and height, or the size in surface pixels. */
    val aspectWidth: Float = 1f,
    val aspectHeight: Float = 1f,
    /** Adjust angle after fixed: after the pen lifts, a second drag turns the figure. */
    val adjustAngle: Boolean = false,
    /** The angle the turn snaps to, in degrees; 0 turns freely. */
    val snapAngleDegrees: Float = 0f,
    /** With Line and fill: where the outline's and the inside's colours come from. */
    val lineColor: FigureColorSource = FigureColorSource.MAIN,
    val fillColor: FigureColorSource = FigureColorSource.SUB,
    val lineUserColor: Int = 0xff000000.toInt(),
    val fillUserColor: Int = 0xffffffff.toInt(),
    /** Roundness of corner by length (CSP's Specify length) rather than by ratio. */
    val cornerByLength: Boolean = false,
    /** The length each corner is cut back by, in surface pixels. */
    val cornerLength: Float = 16f,
    /** Continuous curve's Curve, for the tools that place points (the Figure tool's own follows its sub tool). */
    val curve: PolylineCurve = PolylineCurve.STRAIGHT,
    /** Continuous curve's Close line: the finished line joins its end to its start. */
    val closeLine: Boolean = false,
    /** Continuous curve's How to specify for a cubic Bezier: a drag pulls each anchor's handle out (By drag), or taps place anchors and control points in turn (By click). */
    val bezierByDrag: Boolean = true,
    /** Continuous curve's Show line preview: the curve runs on to the pen before the point is placed. */
    val linePreview: Boolean = true,
    /** Continuous curve's Snap angle: lines and each new segment turn in steps of [lineSnapDegrees]. */
    val lineSnap: Boolean = false,
    val lineSnapDegrees: Float = 45f,
    /** Continuous curve's Add/delete control points while drawing: a tap on a placed point removes it, a tap on the line adds one. */
    val addDeletePoints: Boolean = true,
) {
    /** The same options with every value in its range. */
    fun normalized(): FigureOptions = copy(
        aspectKind = aspectKind.takeIf { it != FigureAspect.FREE } ?: FigureAspect.RATIO,
        cornerRoundness = cornerRoundness.finiteOr(0f).coerceIn(0f, 1f),
        aspectWidth = aspectWidth.finiteOr(1f).coerceIn(MINIMUM_ASPECT, MAXIMUM_ASPECT),
        aspectHeight = aspectHeight.finiteOr(1f).coerceIn(MINIMUM_ASPECT, MAXIMUM_ASPECT),
        snapAngleDegrees = snapAngleDegrees.finiteOr(0f).coerceIn(0f, 90f),
        cornerLength = cornerLength.finiteOr(16f).coerceIn(0f, MAXIMUM_CORNER_LENGTH),
        lineSnapDegrees = lineSnapDegrees.finiteOr(45f).coerceIn(1f, 90f),
    )

    /** The outline's colour: with Line and fill its own choice, otherwise the main colour, as CSP. */
    fun lineColorOf(main: Int, sub: Int): Int = if (lineFill != FigureLineFill.BOTH) main else pick(lineColor, main, sub, lineUserColor)

    /** The inside's colour: with Line and fill its own choice; Create fill uses the main colour. */
    fun fillColorOf(main: Int, sub: Int): Int = if (lineFill != FigureLineFill.BOTH) main else pick(fillColor, main, sub, fillUserColor)

    private fun pick(source: FigureColorSource, main: Int, sub: Int, user: Int) = when (source) {
        FigureColorSource.MAIN -> main
        FigureColorSource.SUB -> sub
        FigureColorSource.USER -> user
    }

    companion object {
        const val MINIMUM_ASPECT = 1f
        const val MAXIMUM_ASPECT = 4000f
        const val MAXIMUM_CORNER_LENGTH = 1000f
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
