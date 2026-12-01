package app.inkloom.settings

/** CSP's Control point Process. */
enum class ControlPointOperation { MOVE, ADD, DELETE, SWITCH_CORNER, WIDTH, OPACITY, SPLIT }

/** CSP's Adjust line width Process. */
enum class LineWidthProcess { THICKEN, NARROW, SCALE_UP, SCALE_DOWN, FIX }

/**
 * The Correct line sub tools' own settings, stored as one value: Control point's process, Adjust
 * line width's process and Process whole line, and Pinch vector line's Fix end and Effect range
 * (a fraction of the line's length). The strength of each stays Correct line's amount.
 */
data class VectorEditOptions(
    val controlPoint: ControlPointOperation = ControlPointOperation.MOVE,
    val widthProcess: LineWidthProcess = LineWidthProcess.THICKEN,
    val wholeLine: Boolean = false,
    val pinchFixEnd: Boolean = true,
    val pinchRange: Float = .5f,
    /** Simplify vector line's Smooth corner: corners simplify too; off keeps them. */
    val simplifySmoothCorner: Boolean = true,
    /** Simplify vector line's Convert curve: what is simplified becomes a smooth curve through the points kept. */
    val simplifyConvertCurve: Boolean = false,
    /** Simplify vector line's Delete short lines: lines shorter than the tool's size go. */
    val simplifyDeleteShort: Boolean = false,
    /** Remove dust: the largest speck (px) taken as dust, and how it is replaced. */
    val dustSize: Int = 5,
    val dustMode: app.inkloom.engine.v5.tools.DustMode = app.inkloom.engine.v5.tools.DustMode.TRANSPARENCY,
    /** Select dust: 0 dust on transparency, 1 dust on white background, 2 transparent gaps. */
    val dustSelect: Int = 0,
) {
    fun encode(): String = "point=${controlPoint.name},width=${widthProcess.name},whole=${if (wholeLine) 1 else 0}," +
        "fixEnd=${if (pinchFixEnd) 1 else 0},range=$pinchRange,corner=${if (simplifySmoothCorner) 1 else 0}," +
        "curve=${if (simplifyConvertCurve) 1 else 0},short=${if (simplifyDeleteShort) 1 else 0},dust=$dustSize,dustMode=${dustMode.name},dustSelect=$dustSelect"

    companion object {
        fun decode(raw: String?): VectorEditOptions {
            val values = raw.orEmpty().split(',').associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
            val defaults = VectorEditOptions()
            return VectorEditOptions(
                controlPoint = ControlPointOperation.entries.firstOrNull { it.name == values["point"] } ?: defaults.controlPoint,
                widthProcess = LineWidthProcess.entries.firstOrNull { it.name == values["width"] } ?: defaults.widthProcess,
                wholeLine = values["whole"]?.let { it == "1" } ?: defaults.wholeLine,
                pinchFixEnd = values["fixEnd"]?.let { it == "1" } ?: defaults.pinchFixEnd,
                pinchRange = values["range"]?.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(.05f, 1f) ?: defaults.pinchRange,
                simplifySmoothCorner = values["corner"]?.let { it == "1" } ?: defaults.simplifySmoothCorner,
                simplifyConvertCurve = values["curve"]?.let { it == "1" } ?: defaults.simplifyConvertCurve,
                simplifyDeleteShort = values["short"]?.let { it == "1" } ?: defaults.simplifyDeleteShort,
                dustSize = values["dust"]?.toIntOrNull()?.coerceIn(1, app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE) ?: defaults.dustSize,
                dustMode = app.inkloom.engine.v5.tools.DustMode.entries.firstOrNull { it.name == values["dustMode"] } ?: defaults.dustMode,
                dustSelect = values["dustSelect"]?.toIntOrNull()?.coerceIn(0, 2) ?: defaults.dustSelect,
            )
        }
    }
}
