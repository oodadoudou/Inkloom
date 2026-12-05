package app.inkloom.document

/** CSP's Object tool moving and scaling a whole frame; page fractions. */
object FrameTransform {
    /** [frame] moved by ([dx], [dy]). */
    fun moved(frame: ComicFrame, dx: Float, dy: Float): ComicFrame =
        frame.copy(points = frame.points.mapIndexed { i, v -> v + if (i % 2 == 0) dx else dy })

    /** [frame] scaled by [sx] and [sy] about ([anchorX], [anchorY]). */
    fun scaled(frame: ComicFrame, sx: Float, sy: Float, anchorX: Float, anchorY: Float): ComicFrame =
        frame.copy(points = frame.points.mapIndexed { i, v -> if (i % 2 == 0) anchorX + (v - anchorX) * sx else anchorY + (v - anchorY) * sy })

    /** [frames] with frame [id] replaced by [change] of it. */
    fun replaced(frames: List<ComicFrame>, id: String, change: (ComicFrame) -> ComicFrame): List<ComicFrame> =
        frames.map { if (it.id == id) change(it) else it }
}
