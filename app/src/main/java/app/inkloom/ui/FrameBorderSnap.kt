package app.inkloom.ui

import app.inkloom.document.ComicFrame
import app.inkloom.document.FrameHandle
import kotlin.math.abs

/** The Object tool's Snap to other frame borders: a moved corner or side lands on the side lines of other frames or their extensions. */
internal object FrameBorderSnap {
    /** The move ([dx], [dy]) of [handle] in page fractions, snapped within [reachX] / [reachY] fractions. */
    fun snapped(frames: List<ComicFrame>, handle: FrameHandle, dx: Float, dy: Float, reachX: Float, reachY: Float): Pair<Float, Float> {
        val frame = frames.firstOrNull { it.id == handle.frameId } ?: return dx to dy
        val moved = if (handle.edge) listOf(handle.index, (handle.index + 1) % frame.count) else listOf(handle.index)
        val others = frames.filter { it.id != frame.id }
        val xs = others.flatMap { f -> (0 until f.count).map { f.x(it) } }
        val ys = others.flatMap { f -> (0 until f.count).map { f.y(it) } }
        return nearest(moved.map { frame.x(it) }, xs, dx, reachX) to nearest(moved.map { frame.y(it) }, ys, dy, reachY)
    }

    /** The move ([dx], [dy]) of the whole frame [frameId], snapped as its corners would be. */
    fun snappedFrame(frames: List<ComicFrame>, frameId: String, dx: Float, dy: Float, reachX: Float, reachY: Float): Pair<Float, Float> {
        val frame = frames.firstOrNull { it.id == frameId } ?: return dx to dy
        val others = frames.filter { it.id != frameId }
        val xs = others.flatMap { f -> (0 until f.count).map { f.x(it) } }
        val ys = others.flatMap { f -> (0 until f.count).map { f.y(it) } }
        return nearest((0 until frame.count).map { frame.x(it) }, xs, dx, reachX) to nearest((0 until frame.count).map { frame.y(it) }, ys, dy, reachY)
    }

    private fun nearest(values: List<Float>, lines: List<Float>, move: Float, reach: Float): Float {
        var best = move; var gap = reach
        values.forEach { v -> lines.forEach { line -> val d = abs(v + move - line); if (d < gap) { gap = d; best = line - v } } }
        return best
    }
}
