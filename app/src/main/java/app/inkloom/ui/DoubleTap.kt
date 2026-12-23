package app.inkloom.ui

import kotlin.math.hypot

/** Tells a second tap at the same place from two strokes or two separate taps. */
internal class DoubleTap(private val withinMs: Long = 300L) {
    private class Point(val x: Float, val y: Float, val atMs: Long)

    private var down: Point? = null
    private var last: Point? = null

    fun down(x: Float, y: Float, atMs: Long) { down = Point(x, y, atMs) }

    /** The contact lifted at ([x], [y]): true when it is the second tap within [slop] of the first. */
    fun up(x: Float, y: Float, atMs: Long, slop: Float): Boolean {
        val from = down
        down = null
        val tap = from != null && atMs - from.atMs <= withinMs && hypot(x - from.x, y - from.y) <= slop
        val before = last
        last = if (tap) Point(x, y, atMs) else null
        if (!tap || before == null || atMs - before.atMs > withinMs * 2 || hypot(x - before.x, y - before.y) > slop) return false
        last = null
        return true
    }

    fun forget() { down = null; last = null }
}
