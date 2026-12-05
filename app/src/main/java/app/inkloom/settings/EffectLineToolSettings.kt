package app.inkloom.settings

import app.inkloom.document.EffectLineKind
import kotlinx.serialization.Serializable

/** CSP's Comic tool groups Effect lines (flash), Focus lines and Speed lines, sub tool by sub tool. */
@Serializable
enum class EffectLineTool(val kind: EffectLineKind) {
    FLASH_PATTERN(EffectLineKind.FLASH), FLASH(EffectLineKind.FLASH), DENSE_FLASH(EffectLineKind.FLASH),
    SEA_URCHIN_FLASH(EffectLineKind.FLASH), FIREWORK(EffectLineKind.FLASH),
    SCATTERED_FOCUS(EffectLineKind.FOCUS), DARK_FOCUS_CURVED(EffectLineKind.FOCUS), DENSE_FOCUS(EffectLineKind.FOCUS),
    BRIGHTNESS(EffectLineKind.FOCUS), BURST(EffectLineKind.FOCUS),
    SCATTERED_SPEED(EffectLineKind.SPEED), DARK_SPEED(EffectLineKind.SPEED), GLOOM(EffectLineKind.SPEED), RAIN(EffectLineKind.SPEED);

    /** Dark focus lines (curved) take their reference line as tapped curve points. */
    val curvedReference: Boolean get() = this == DARK_FOCUS_CURVED
}

/** CSP's Destination layer. */
@Serializable
enum class EffectLineDestination { EDITING_LAYER, NEW_LAYER, LINES_LAYER }

/** CSP's Reference position: Starting point / Inner side, Middle point, Ending point / Outer side. */
@Serializable
enum class EffectLineBase { START, MIDDLE, END }

/** CSP's Continuous curve > Curve for the speed lines' reference line: dragged straight, or tapped points joined as a spline or as quadratic / cubic Bezier segments. */
@Serializable
enum class EffectLineCurve { STRAIGHT, SPLINE, QUADRATIC, CUBIC }

/** CSP's Line color and Fill color: Main color, Sub color or User color. */
@Serializable
enum class EffectLineColor { MAIN, SUB, USER }

/**
 * One effect line sub tool's Tool property, CSP's columns: Brush size and its Disarray, Starting and
 * ending by percentage, Ink, Drawing interval, Drawing position and the Focus lines / Speed lines
 * category. Lengths are page pixels; disarrays and tapers are percent.
 */
@Serializable
data class EffectLineValues(
    val brushSize: Float = 8f, val sizeDisarrayOn: Boolean = false, val sizeDisarray: Int = 50,
    val taperInOn: Boolean = true, val taperIn: Int = 100, val taperOutOn: Boolean = false, val taperOut: Int = 30,
    val opacity: Int = 100, val blend: app.inkloom.document.LayerBlendMode = app.inkloom.document.LayerBlendMode.NORMAL, val antiAlias: Int = 0,
    val gapByDistance: Boolean = false, val gapAngle: Float = 2f, val gapDistance: Float = 10f,
    val gapDisarrayOn: Boolean = true, val gapDisarray: Int = 50,
    val groupOn: Boolean = false, val groupSize: Int = 5, val groupDisarrayOn: Boolean = true, val groupDisarray: Int = 25, val groupGap: Int = 10,
    val maxLines: Int = 200,
    val length: Float = 500f, val lengthDisarrayOn: Boolean = false, val lengthDisarray: Int = 10, val extend: Boolean = true,
    val base: EffectLineBase = EffectLineBase.START, val startGapOn: Boolean = true, val startGap: Float = 100f,
    val jagOn: Boolean = false, val jagNumber: Int = 24, val jagLength: Float = 20f,
    val destination: EffectLineDestination = EffectLineDestination.NEW_LAYER, val toning: Boolean = false,
    val useRuler: Boolean = true, val makeCurve: Boolean = false,
    val fillOn: Boolean = false, val fillOpacity: Int = 100,
    val lineColor: EffectLineColor = EffectLineColor.MAIN, val lineUser: Long = 0xFF000000,
    val fillColor: EffectLineColor = EffectLineColor.SUB, val fillUser: Long = 0xFFFFFFFF,
    val angle: Float = 0f, val fromCenter: Boolean = true, val aspect: Boolean = false,
    val curve: EffectLineCurve = EffectLineCurve.STRAIGHT,
) {
    fun normalized(): EffectLineValues = copy(
        brushSize = brushSize.coerceIn(.1f, MAX_SIZE), sizeDisarray = sizeDisarray.coerceIn(0, 100),
        taperIn = taperIn.coerceIn(0, 100), taperOut = taperOut.coerceIn(0, 100), opacity = opacity.coerceIn(0, 100), antiAlias = antiAlias.coerceIn(0, 3),
        gapAngle = gapAngle.coerceIn(.1f, 90f), gapDistance = gapDistance.coerceIn(1f, MAX_GAP), gapDisarray = gapDisarray.coerceIn(0, 100),
        groupSize = groupSize.coerceIn(1, 100), groupDisarray = groupDisarray.coerceIn(0, 100), groupGap = groupGap.coerceIn(0, 100),
        maxLines = maxLines.coerceIn(1, MAX_LINES), length = length.coerceIn(1f, MAX_LENGTH), lengthDisarray = lengthDisarray.coerceIn(0, 100),
        startGap = startGap.coerceIn(0f, MAX_LENGTH), jagNumber = jagNumber.coerceIn(3, 360), jagLength = jagLength.coerceIn(0f, MAX_LENGTH),
        fillOpacity = fillOpacity.coerceIn(0, 100), angle = ((angle % 360f) + 360f) % 360f,
    )

    companion object {
        const val MAX_SIZE = 500f
        const val MAX_GAP = 1000f
        const val MAX_LENGTH = 10000f
        const val MAX_LINES = 1000

        /** CSP's initial settings for [tool], read from its tool database. */
        fun defaults(tool: EffectLineTool): EffectLineValues = when (tool) {
            EffectLineTool.FLASH_PATTERN -> flash(10f, inOn = false, inPct = 100, outOn = true, outPct = 10, gap = 10f, gapDis = false to 10,
                length = 2000f, lenDis = false to 10, base = EffectLineBase.END, start = false to 50f, jag = true to (32 to 200f), fill = false)
            EffectLineTool.FLASH -> flash(10f, inOn = true, inPct = 50, outOn = true, outPct = 50, gap = 60f, gapDis = true to 75,
                length = 300f, lenDis = true to 25, base = EffectLineBase.MIDDLE, start = true to 10f, jag = false to (24 to 100f), fill = true).copy(gapAngle = 8f)
            EffectLineTool.DENSE_FLASH -> flash(8f, inOn = false, inPct = 50, outOn = true, outPct = 100, gap = 15f, gapDis = false to 25,
                length = 400f, lenDis = true to 25, base = EffectLineBase.START, start = false to 10f, jag = false to (24 to 100f), fill = true).copy(gapAngle = 8f)
            EffectLineTool.SEA_URCHIN_FLASH -> flash(8f, inOn = true, inPct = 40, outOn = true, outPct = 40, gap = 8f, gapDis = false to 10,
                length = 300f, lenDis = false to 10, base = EffectLineBase.MIDDLE, start = true to 20f, jag = true to (24 to 100f), fill = true)
            EffectLineTool.FIREWORK -> flash(50f, inOn = true, inPct = 100, outOn = false, outPct = 50, gap = 8f, gapDis = true to 50,
                length = 300f, lenDis = true to 25, base = EffectLineBase.START, start = true to 30f, jag = false to (24 to 100f), fill = true)
                .copy(gapByDistance = false, gapAngle = 30f, toning = true)
            EffectLineTool.SCATTERED_FOCUS -> EffectLineValues(brushSize = 8f, groupOn = true, groupGap = 8)
            EffectLineTool.DARK_FOCUS_CURVED -> EffectLineValues(brushSize = 20f, sizeDisarrayOn = true, sizeDisarray = 100, gapByDistance = true,
                gapDisarray = 75, groupOn = true, groupSize = 10, groupDisarray = 75, groupGap = 4, destination = EffectLineDestination.LINES_LAYER)
            EffectLineTool.DENSE_FOCUS -> EffectLineValues(brushSize = 8f, gapByDistance = true, gapDistance = 15f, startGap = 50f,
                jagOn = true, jagNumber = 36, jagLength = 300f)
            EffectLineTool.BRIGHTNESS -> EffectLineValues(brushSize = 3f, sizeDisarrayOn = true, sizeDisarray = 25, taperIn = 50, taperOutOn = true,
                gapByDistance = true, gapDistance = 5f, length = 30f, lengthDisarrayOn = true, lengthDisarray = 50, extend = false, startGap = 400f,
                jagNumber = 36, jagLength = 300f)
            EffectLineTool.BURST -> EffectLineValues(brushSize = 10f, sizeDisarrayOn = true, taperIn = 50, taperOutOn = true, taperOut = 50,
                gapByDistance = true, length = 300f, lengthDisarrayOn = true, lengthDisarray = 50, extend = false, base = EffectLineBase.END,
                startGap = 200f, jagNumber = 36, jagLength = 300f, aspect = true)
            EffectLineTool.SCATTERED_SPEED -> speed(4f, true to 50, 20 to 20, gap = 30f, gapDis = 50, group = Triple(true, 3, 25), max = 200,
                length = 500f, lenDis = false to 25, extend = true, base = EffectLineBase.MIDDLE, start = 50f, angle = 0f)
            EffectLineTool.DARK_SPEED -> speed(8f, true to 75, 30 to 30, gap = 13f, gapDis = 50, group = Triple(true, 10, 75), max = 300,
                length = 500f, lenDis = false to 25, extend = true, base = EffectLineBase.MIDDLE, start = 100f, angle = 0f)
                .copy(destination = EffectLineDestination.LINES_LAYER)
            EffectLineTool.GLOOM -> speed(5f, false to 25, null to 30, gap = 12f, gapDis = 10, group = Triple(false, 3, 25), max = 200,
                length = 500f, lenDis = false to 25, extend = true, base = EffectLineBase.END, start = 50f, angle = 90f).copy(taperIn = 20)
            EffectLineTool.RAIN -> speed(3f, true to 50, 40 to 40, gap = 20f, gapDis = 50, group = Triple(false, 3, 25), max = 200,
                length = 100f, lenDis = true to 50, extend = false, base = EffectLineBase.MIDDLE, start = 1000f, angle = 90f)
        }

        private fun flash(size: Float, inOn: Boolean, inPct: Int, outOn: Boolean, outPct: Int, gap: Float, gapDis: Pair<Boolean, Int>,
                          length: Float, lenDis: Pair<Boolean, Int>, base: EffectLineBase, start: Pair<Boolean, Float>,
                          jag: Pair<Boolean, Pair<Int, Float>>, fill: Boolean) = EffectLineValues(
            brushSize = size, taperInOn = inOn, taperIn = inPct, taperOutOn = outOn, taperOut = outPct,
            gapByDistance = true, gapDistance = gap, gapDisarrayOn = gapDis.first, gapDisarray = gapDis.second,
            length = length, lengthDisarrayOn = lenDis.first, lengthDisarray = lenDis.second, extend = false, base = base,
            startGapOn = start.first, startGap = start.second, jagOn = jag.first, jagNumber = jag.second.first, jagLength = jag.second.second,
            useRuler = false, fillOn = fill, fromCenter = false)

        private fun speed(size: Float, sizeDis: Pair<Boolean, Int>, taper: Pair<Int?, Int>, gap: Float, gapDis: Int, group: Triple<Boolean, Int, Int>,
                          max: Int, length: Float, lenDis: Pair<Boolean, Int>, extend: Boolean, base: EffectLineBase, start: Float, angle: Float) =
            EffectLineValues(brushSize = size, sizeDisarrayOn = sizeDis.first, sizeDisarray = sizeDis.second,
                taperInOn = taper.first != null, taperIn = taper.first ?: 20, taperOutOn = true, taperOut = taper.second,
                gapByDistance = true, gapDistance = gap, gapDisarray = gapDis, groupOn = group.first, groupSize = group.second,
                groupDisarray = group.third, groupGap = 4, maxLines = max, length = length, lengthDisarrayOn = lenDis.first,
                lengthDisarray = lenDis.second, extend = extend, base = base, startGap = start, angle = angle)
    }
}

/** The chosen effect line sub tool (null: the Comic tool's frame or balloon sub tools) and each sub tool's settings. */
@Serializable
data class EffectLineToolSettings(val tool: EffectLineTool? = null, val values: Map<EffectLineTool, EffectLineValues> = emptyMap()) {
    fun values(tool: EffectLineTool): EffectLineValues = (values[tool] ?: EffectLineValues.defaults(tool)).normalized()
    fun with(tool: EffectLineTool, next: EffectLineValues): EffectLineToolSettings = copy(values = values + (tool to next.normalized()))
}
