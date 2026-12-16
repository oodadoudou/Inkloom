package app.inkloom.document

import kotlinx.serialization.Serializable

/** Native V5 correction sub-tool identifiers. Geometry is implemented only by V5 tools. */
/** Ruler sub tools, plus Edit for moving and reshaping the active layer's rulers. */
enum class RulerToolMode { EDIT, STRAIGHT, CURVE, POLYLINE, RECTANGLE, ELLIPSE, POLYGON, PEN, SPECIAL, GUIDE, PERSPECTIVE, SYMMETRY }

/** Correct line sub tools for vector lines. */
enum class CorrectLineMode {
    SMOOTH, SIMPLIFY, ADJUST_WIDTH, REDRAW_WIDTH, CONNECT, CONTROL_POINTS,
    /** The line layer's Pressure, Change width and Change colour tools, as the reference app has them. */
    PRESSURE, CHANGE_WIDTH, CHANGE_COLOR,
    REDRAW_LINE, PINCH, REMOVE_DUST, SELECT_DUST,
}

/** Native V5 raster deformation modes. */
@Serializable
enum class LiquifyMode {
    PUSH,
    PUSH_LEFT,
    PUSH_RIGHT,
    TWIRL_CLOCKWISE,
    TWIRL_COUNTERCLOCKWISE,
    PINCH,
    EXPAND,
    CRYSTALS,
    EDGE,
    RECONSTRUCT,
}
