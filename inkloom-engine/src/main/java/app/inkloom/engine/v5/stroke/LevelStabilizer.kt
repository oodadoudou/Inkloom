package app.inkloom.engine.v5.stroke

import app.inkloom.engine.v5.coordinates.DocumentPoint
import kotlin.math.hypot

/**
 * Stabilizer levels as one number: 0 is off, 1..15 average the pen over a window that grows with
 * the level, and S-1..S-7 (stored as 16..22) hold a slow pen back much more, and a fast one less.
 */
object StabilizerLevel {
    const val OFF = 0
    const val NUMBERED_MAXIMUM = 15
    const val SPEED_FIRST = 16
    const val SPEED_LAST = 22
    val all: List<Int> = (OFF..SPEED_LAST).toList()

    fun normalize(level: Int): Int = level.coerceIn(OFF, SPEED_LAST)
    fun speedAdaptive(level: Int): Boolean = level >= SPEED_FIRST
    fun label(level: Int): String = if (speedAdaptive(level)) "S-${level - NUMBERED_MAXIMUM}" else "${normalize(level)}"

    /** How far back (ms) the average reaches for a slow pen. */
    fun windowMillis(level: Int): Float {
        val l = normalize(level)
        return when {
            l == OFF -> 0f
            speedAdaptive(l) -> S_BASE_MS + (l - NUMBERED_MAXIMUM) * S_STEP_MS
            else -> l * NUMBERED_STEP_MS
        }
    }

    /** Numbered levels reach back this many ms each (15 is 180 ms). */
    const val NUMBERED_STEP_MS = 12f
    /** S-1 reaches back 160 ms and each S level 40 ms more (S-7 is 400 ms) when the pen is slow. */
    const val S_BASE_MS = 120f
    const val S_STEP_MS = 40f
    /** At this pen speed (document px per ms) an S level is down to [S_FAST_SHARE] of its window. */
    const val S_FAST_PIXELS_PER_MS = 2.5f
    const val S_FAST_SHARE = .2f
    /** Samples stand for this long each when the input carries no time. */
    const val UNTIMED_SAMPLE_MS = 8f
}

/**
 * Weighted moving average of the recent pen positions: every output is the average of the raw
 * points in the level's window, newer points counting more (a triangular weight). It never
 * revisits an emitted point and adds nothing at pen-up.
 */
class LevelStabilizer(level: Int) {
    private val level = StabilizerLevel.normalize(level)
    private val baseWindowNanos = (StabilizerLevel.windowMillis(this.level) * 1_000_000f).toLong()
    private val xs = ArrayDeque<Float>()
    private val ys = ArrayDeque<Float>()
    private val times = ArrayDeque<Long>()
    private var untimedClock = 0L
    private var speed = 0f

    fun apply(point: DocumentPoint, timeNanos: Long = 0L): DocumentPoint {
        if (baseWindowNanos <= 0L) return point
        // Input without timestamps advances an even clock, so the window still spans samples.
        val time = if (timeNanos > 0L) timeNanos else (untimedClock + (StabilizerLevel.UNTIMED_SAMPLE_MS * 1_000_000f).toLong()).also { untimedClock = it }
        if (times.isNotEmpty()) {
            val elapsedMs = (time - times.last()) / 1_000_000f
            if (elapsedMs > 0f) speed += (hypot(point.x - xs.last(), point.y - ys.last()) / elapsedMs - speed) * .3f
        }
        xs.addLast(point.x); ys.addLast(point.y); times.addLast(time)
        val window = windowNanos()
        while (times.size > 1 && time - times.first() > window) { xs.removeFirst(); ys.removeFirst(); times.removeFirst() }
        var sx = 0.0; var sy = 0.0; var sw = 0.0
        for (i in times.indices) {
            val age = (time - times[i]).toDouble()
            val weight = (1.0 - age / (window + 1.0)).coerceAtLeast(.02)
            sx += xs[i] * weight; sy += ys[i] * weight; sw += weight
        }
        return DocumentPoint((sx / sw).toFloat(), (sy / sw).toFloat())
    }

    private fun windowNanos(): Long {
        if (!StabilizerLevel.speedAdaptive(level)) return baseWindowNanos
        val fast = (speed / StabilizerLevel.S_FAST_PIXELS_PER_MS).coerceIn(0f, 1f)
        return (baseWindowNanos * (1f - (1f - StabilizerLevel.S_FAST_SHARE) * fast)).toLong()
    }
}
