package app.inkloom.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import app.inkloom.document.ComicFrame
import app.inkloom.document.FrameRotation
import app.inkloom.document.FrameTransform
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * CSP's Object tool on a selected frame: an outer bounding box whose handles scale the frame, a
 * rotation knob above it that turns the frame about the box's centre (45° steps with Shift), and a
 * drag on the frame's line that moves the whole frame. View pixels throughout.
 */
internal class FrameObjectTransform(private val density: Float) {
    private enum class Kind { TURN, SCALE, MOVE }

    /** The frame the Object tool selected, or null. */
    var frameId: String? = null
    private var kind: Kind? = null
    private var handle = 0
    private var fromX = 0f
    private var fromY = 0f
    private var toX = 0f
    private var toY = 0f
    private var shift = false
    /** Snaps a whole-frame move (page fractions) to other frame borders. */
    var snapMove: (ComicFrame, Float, Float) -> Pair<Float, Float> = { _, dx, dy -> dx to dy }
    val busy: Boolean get() = kind != null

    private fun frameIn(frames: List<ComicFrame>) = frames.firstOrNull { it.id == frameId }

    /** The frame's bounding box, view pixels. */
    private fun bounds(frame: ComicFrame, width: Float, height: Float) = RectF(
        (0 until frame.count).minOf(frame::x) * width, (0 until frame.count).minOf(frame::y) * height,
        (0 until frame.count).maxOf(frame::x) * width, (0 until frame.count).maxOf(frame::y) * height)

    /** The outer box, drawn a little outside the frame so its handles stand apart from the frame's corners. */
    private fun outer(frame: ComicFrame, width: Float, height: Float, scale: Float) =
        bounds(frame, width, height).apply { val g = BOX_GAP_DP * density / scale; inset(-g, -g) }

    /** Corners top-left, top-right, bottom-right, bottom-left, then the middles of the top, right, bottom and left sides. */
    private fun handles(box: RectF) = listOf(box.left to box.top, box.right to box.top, box.right to box.bottom, box.left to box.bottom,
        box.centerX() to box.top, box.right to box.centerY(), box.centerX() to box.bottom, box.left to box.centerY())

    private fun knob(frame: ComicFrame, width: Float, height: Float, scale: Float): Pair<Float, Float> {
        val box = outer(frame, width, height, scale)
        return box.centerX() to box.top - KNOB_OFFSET_DP * density / scale
    }

    private fun knobHit(frame: ComicFrame, x: Float, y: Float, width: Float, height: Float, scale: Float) =
        knob(frame, width, height, scale).let { (kx, ky) -> hypot(x - kx, y - ky) <= REACH_DP * density / scale }

    private fun handleAt(frame: ComicFrame, x: Float, y: Float, width: Float, height: Float, scale: Float): Int? {
        val reach = HANDLE_REACH_DP * density / scale
        return handles(outer(frame, width, height, scale)).withIndex().filter { (_, p) -> hypot(x - p.first, y - p.second) <= reach }
            .minByOrNull { (_, p) -> hypot(x - p.first, y - p.second) }?.index
    }

    /** True when ([x], [y]) is on the selected frame's knob or a box handle. */
    fun hits(frames: List<ComicFrame>, x: Float, y: Float, width: Float, height: Float, scale: Float): Boolean {
        val frame = frameIn(frames) ?: return false
        return knobHit(frame, x, y, width, height, scale) || handleAt(frame, x, y, width, height, scale) != null
    }

    /** Starts a turn on the knob or a scale on a box handle of the selected frame. */
    fun begin(frames: List<ComicFrame>, x: Float, y: Float, width: Float, height: Float, scale: Float): Boolean {
        val frame = frameIn(frames) ?: return false
        kind = when {
            knobHit(frame, x, y, width, height, scale) -> Kind.TURN
            else -> handleAt(frame, x, y, width, height, scale)?.let { handle = it; Kind.SCALE }
        } ?: return false
        start(x, y)
        return true
    }

    /** Starts moving the whole frame [id], grabbed by its line. */
    fun beginMove(id: String, x: Float, y: Float) { frameId = id; kind = Kind.MOVE; start(x, y) }

    private fun start(x: Float, y: Float) { fromX = x; fromY = y; toX = x; toY = y; shift = false }

    fun drag(x: Float, y: Float, shift: Boolean) { toX = x; toY = y; this.shift = shift }

    /** Ends the gesture: the edit to apply, or null when the frame did not change. */
    fun end(frames: List<ComicFrame>, width: Float, height: Float, pageWidth: Float, pageHeight: Float): FrameEditRequest? {
        val id = frameId; val frame = frameIn(frames)
        val request = if (id == null || frame == null) null else when (kind) {
            Kind.TURN -> angle(frame, width, height).takeIf { abs(it) > MIN_CHANGE }?.let { FrameEditRequest.Rotate(id, it) }
            Kind.SCALE -> scaling(frame, width, height).takeIf { (sx, sy) -> abs(sx - 1f) > MIN_CHANGE || abs(sy - 1f) > MIN_CHANGE }
                ?.let { (sx, sy, a) -> FrameEditRequest.Scale(id, sx, sy, a.first, a.second) }
            Kind.MOVE -> move(frame, width, height).takeIf { (dx, dy) -> abs(dx) > MIN_CHANGE || abs(dy) > MIN_CHANGE }
                ?.let { (dx, dy) -> FrameEditRequest.Translate(id, dx, dy) }
            null -> null
        }
        kind = null
        return request
    }

    fun cancel() { kind = null }

    private fun angle(frame: ComicFrame, width: Float, height: Float): Float {
        val (cx, cy) = FrameRotation.centre(frame)
        return FrameRotation.angle(cx * width, cy * height, fromX, fromY, toX, toY, FrameRotation.SHIFT_STEP.takeIf { shift })
    }

    private fun move(frame: ComicFrame, width: Float, height: Float) = snapMove(frame, (toX - fromX) / width, (toY - fromY) / height)

    /** The scale of the dragged box handle about the opposite side or corner: sx, sy and the anchor in page fractions. */
    private fun scaling(frame: ComicFrame, width: Float, height: Float): Triple<Float, Float, Pair<Float, Float>> {
        val b = bounds(frame, width, height)
        val dx = toX - fromX; val dy = toY - fromY
        val movesLeft = handle in LEFT; val movesRight = handle in RIGHT
        val movesTop = handle in TOP; val movesBottom = handle in BOTTOM
        val minSide = MIN_SIDE_DP * density
        val w = max(b.width(), 1f); val h = max(b.height(), 1f)
        var sx = when { movesLeft -> (w - dx) / w; movesRight -> (w + dx) / w; else -> 1f }.coerceAtLeast(minSide / w)
        var sy = when { movesTop -> (h - dy) / h; movesBottom -> (h + dy) / h; else -> 1f }.coerceAtLeast(minSide / h)
        // Shift on a corner keeps the frame's proportions.
        if (shift && handle < 4) { val s = max(sx, sy); sx = s; sy = s }
        val ax = if (movesLeft) b.right else b.left; val ay = if (movesTop) b.bottom else b.top
        return Triple(sx, sy, ax / width to ay / height)
    }

    /** [frames] as they look during the gesture. */
    fun shown(frames: List<ComicFrame>, width: Float, height: Float, pageWidth: Float, pageHeight: Float): List<ComicFrame> {
        val id = frameId ?: return frames
        val frame = frameIn(frames) ?: return frames
        val changed = when (kind) {
            Kind.TURN -> FrameRotation.rotated(frame, angle(frame, width, height), pageWidth, pageHeight)
            Kind.SCALE -> scaling(frame, width, height).let { (sx, sy, a) -> FrameTransform.scaled(frame, sx, sy, a.first, a.second) }
            Kind.MOVE -> move(frame, width, height).let { (dx, dy) -> FrameTransform.moved(frame, dx, dy) }
            null -> return frames
        }
        return FrameTransform.replaced(frames, id, { changed })
    }

    /** The selected frame's outer box, its handles and the knob, around [frames] as shown. */
    fun draw(canvas: Canvas, frames: List<ComicFrame>, width: Float, height: Float, scale: Float, line: Paint, fill: Paint) {
        val frame = frameIn(frames) ?: return
        val box = outer(frame, width, height, scale)
        canvas.drawRect(box, line)
        val (kx, ky) = knob(frame, width, height, scale)
        canvas.drawLine(kx, box.top, kx, ky, line)
        val r = KNOB_DP * density / scale
        canvas.drawCircle(kx, ky, r, fill); canvas.drawCircle(kx, ky, r, line)
        val s = HANDLE_DP * density / scale
        handles(box).forEach { (hx, hy) -> canvas.drawRect(hx - s, hy - s, hx + s, hy + s, fill); canvas.drawRect(hx - s, hy - s, hx + s, hy + s, line) }
    }

    private companion object {
        const val BOX_GAP_DP = 12f
        const val KNOB_OFFSET_DP = 24f
        const val KNOB_DP = 6f
        const val HANDLE_DP = 4f
        const val REACH_DP = 16f
        const val HANDLE_REACH_DP = 12f
        const val MIN_SIDE_DP = 8f
        const val MIN_CHANGE = 1e-4f
        val LEFT = setOf(0, 3, 7)
        val RIGHT = setOf(1, 2, 5)
        val TOP = setOf(0, 1, 4)
        val BOTTOM = setOf(2, 3, 6)
    }
}
