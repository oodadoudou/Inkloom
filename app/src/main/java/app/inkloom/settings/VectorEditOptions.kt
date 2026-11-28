package app.inkloom.settings

/** CSP's Control point Process. Adjust opacity is left out: Inkloom's vector lines have one opacity, not one per point. */
enum class ControlPointOperation { MOVE, ADD, DELETE, SWITCH_CORNER, WIDTH, SPLIT }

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
) {
    fun encode(): String = "point=${controlPoint.name},width=${widthProcess.name},whole=${if (wholeLine) 1 else 0}," +
        "fixEnd=${if (pinchFixEnd) 1 else 0},range=$pinchRange"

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
            )
        }
    }
}
