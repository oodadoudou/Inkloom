package app.inkloom.settings

/** CSP's Control point Process. */
enum class ControlPointOperation { MOVE, ADD, DELETE, SWITCH_CORNER, WIDTH, OPACITY, SPLIT }

/** CSP's Adjust line width Process. */
enum class LineWidthProcess { THICKEN, NARROW, SCALE_UP, SCALE_DOWN, FIX }

/** CSP's Pinch vector line ends (VectorPinchOperation): both stay, the far one stays, or neither. */
enum class PinchEnds { FIX_BOTH, FIX_ONE, FREE }

/** How Remove dust's and Select dust's area is drawn: dragged as a figure, a lasso, or a pen stroke. */
enum class DustAreaKind { FIGURE, LASSO, PEN }

/** CSP's Select dust result (SelectCreateType): a new selection, or added to / taken from the current one. */
enum class DustSelectCreate { NEW, ADD, REMOVE }

/**
 * The Correct line and Remove dust sub tools' own settings, stored as one value, with CSP's keys
 * and defaults from its tool database. The strength of each stays Correct line's amount.
 */
data class VectorEditOptions(
    val controlPoint: ControlPointOperation = ControlPointOperation.MOVE,
    val widthProcess: LineWidthProcess = LineWidthProcess.THICKEN,
    val wholeLine: Boolean = false,
    /** VectorAllLayer: Correct line works on every shown, unlocked vector layer, not only the active one. */
    val allLayers: Boolean = true,
    /** Pinch: ends (VectorPinchOperation), range in pixels (VectorPinchArea), pressure on the level, add points, connect. */
    val pinchEnds: PinchEnds = PinchEnds.FIX_BOTH,
    val pinchArea: Float = 30f,
    val pinchPressure: Boolean = true,
    val pinchAddPoints: Boolean = false,
    val pinchConnect: Boolean = false,
    /** Simplify vector line's Smooth corner: corners simplify too; off keeps them. */
    val simplifySmoothCorner: Boolean = true,
    /** Simplify vector line's Convert curve: what is simplified becomes a smooth curve through the points kept. */
    val simplifyConvertCurve: Boolean = false,
    /** VectorWholeForSmooth: the whole line the gesture touches is simplified. */
    val simplifyWholeLine: Boolean = false,
    /** Delete short lines (VectorUseDust) and their length in pixels (VectorDustSize). */
    val simplifyDeleteShort: Boolean = false,
    val deleteShortLength: Float = 5f,
    /** VectorConnectDifferent: Connect joins lines of a different brush or colour too. */
    val connectDifferent: Boolean = false,
    /** Adjust line width: one value per process (LineWidthAddValue … LineWidthConstantValue), and add points. */
    val widthAdd: Float = 1f,
    val widthSubtract: Float = 1f,
    val widthMultiply: Float = 1.1f,
    val widthDivide: Float = .9f,
    val widthConstant: Float = 5f,
    val widthAddPoints: Boolean = true,
    /** Remove dust: the largest speck (px) taken as dust, and how it is replaced. */
    val dustSize: Int = 5,
    val dustMode: app.inkloom.engine.v5.tools.DustMode = app.inkloom.engine.v5.tools.DustMode.TRANSPARENCY,
    val dustArea: DustAreaKind = DustAreaKind.FIGURE,
    /** Select dust: 0 dust on transparency, 1 dust on white background, 2 transparent gaps. */
    val dustSelect: Int = 0,
    val dustSelectCreate: DustSelectCreate = DustSelectCreate.NEW,
    /** Remove dust's Refer other layers: specks touching drawing on the other layers are not dust. */
    val dustReferOthers: Boolean = false,
    /** Redraw vector line: Fix end (VectorPinchOperation, CSP's default the far end), Connect lines, Simplify and its level. */
    val redrawEnds: PinchEnds = PinchEnds.FIX_ONE,
    val redrawConnect: Boolean = false,
    val redrawSimplify: Boolean = false,
    val redrawSimplifyLevel: Int = 5,
) {
    fun encode(): String = listOf(
        "point=${controlPoint.name}", "width=${widthProcess.name}", "whole=${bit(wholeLine)}", "all=${bit(allLayers)}",
        "ends=${pinchEnds.name}", "area=$pinchArea", "pinchPressure=${bit(pinchPressure)}", "pinchAdd=${bit(pinchAddPoints)}",
        "pinchConnect=${bit(pinchConnect)}", "corner=${bit(simplifySmoothCorner)}", "curve=${bit(simplifyConvertCurve)}",
        "wholeSimplify=${bit(simplifyWholeLine)}", "short=${bit(simplifyDeleteShort)}", "shortLength=$deleteShortLength",
        "different=${bit(connectDifferent)}", "add=$widthAdd", "subtract=$widthSubtract", "multiply=$widthMultiply",
        "divide=$widthDivide", "constant=$widthConstant", "widthPoints=${bit(widthAddPoints)}",
        "dust=$dustSize", "dustMode=${dustMode.name}", "dustSelect=$dustSelect",
        "dustCreate=${dustSelectCreate.name}", "dustArea=${dustArea.name}", "dustOthers=${bit(dustReferOthers)}",
        "redrawEnds=${redrawEnds.name}", "redrawConnect=${bit(redrawConnect)}", "redrawSimplify=${bit(redrawSimplify)}", "redrawLevel=$redrawSimplifyLevel",
    ).joinToString(",")

    companion object {
        private fun bit(on: Boolean) = if (on) 1 else 0

        fun decode(raw: String?): VectorEditOptions {
            val values = raw.orEmpty().split(',').associate { it.substringBefore('=').trim() to it.substringAfter('=', "").trim() }
            val d = VectorEditOptions()
            fun flag(key: String, default: Boolean) = values[key]?.let { it == "1" } ?: default
            fun number(key: String, default: Float, range: ClosedFloatingPointRange<Float>) =
                values[key]?.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(range) ?: default
            // Before CSP's three pinch end choices there was one Fix end switch.
            val ends = PinchEnds.entries.firstOrNull { it.name == values["ends"] }
                ?: values["fixEnd"]?.let { if (it == "1") PinchEnds.FIX_BOTH else PinchEnds.FREE } ?: d.pinchEnds
            return VectorEditOptions(
                controlPoint = ControlPointOperation.entries.firstOrNull { it.name == values["point"] } ?: d.controlPoint,
                widthProcess = LineWidthProcess.entries.firstOrNull { it.name == values["width"] } ?: d.widthProcess,
                wholeLine = flag("whole", d.wholeLine),
                allLayers = flag("all", d.allLayers),
                pinchEnds = ends,
                pinchArea = number("area", d.pinchArea, 1f..2000f),
                pinchPressure = flag("pinchPressure", d.pinchPressure),
                pinchAddPoints = flag("pinchAdd", d.pinchAddPoints),
                pinchConnect = flag("pinchConnect", d.pinchConnect),
                simplifySmoothCorner = flag("corner", d.simplifySmoothCorner),
                simplifyConvertCurve = flag("curve", d.simplifyConvertCurve),
                simplifyWholeLine = flag("wholeSimplify", d.simplifyWholeLine),
                simplifyDeleteShort = flag("short", d.simplifyDeleteShort),
                deleteShortLength = number("shortLength", d.deleteShortLength, .1f..2000f),
                connectDifferent = flag("different", d.connectDifferent),
                widthAdd = number("add", d.widthAdd, .1f..1000f),
                widthSubtract = number("subtract", d.widthSubtract, .1f..1000f),
                widthMultiply = number("multiply", d.widthMultiply, 1f..10f),
                widthDivide = number("divide", d.widthDivide, .1f..1f),
                widthConstant = number("constant", d.widthConstant, .1f..1000f),
                widthAddPoints = flag("widthPoints", d.widthAddPoints),
                dustSize = values["dust"]?.toIntOrNull()?.coerceIn(1, app.inkloom.engine.v5.tools.RasterDustFilter.MAX_SIZE) ?: d.dustSize,
                dustMode = app.inkloom.engine.v5.tools.DustMode.entries.firstOrNull { it.name == values["dustMode"] } ?: d.dustMode,
                dustSelect = values["dustSelect"]?.toIntOrNull()?.coerceIn(0, 2) ?: d.dustSelect,
                dustArea = DustAreaKind.entries.firstOrNull { it.name == values["dustArea"] } ?: d.dustArea,
                dustSelectCreate = DustSelectCreate.entries.firstOrNull { it.name == values["dustCreate"] } ?: d.dustSelectCreate,
                dustReferOthers = flag("dustOthers", d.dustReferOthers),
                redrawEnds = PinchEnds.entries.firstOrNull { it.name == values["redrawEnds"] } ?: d.redrawEnds,
                redrawConnect = flag("redrawConnect", d.redrawConnect),
                redrawSimplify = flag("redrawSimplify", d.redrawSimplify),
                redrawSimplifyLevel = values["redrawLevel"]?.toIntOrNull()?.coerceIn(1, 100) ?: d.redrawSimplifyLevel,
            )
        }
    }
}
