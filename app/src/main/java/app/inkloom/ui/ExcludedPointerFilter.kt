package app.inkloom.ui

import android.view.MotionEvent

/** What to do with a packet once some of its pointers are excluded from the canvas. */
internal sealed interface PointerExclusion {
    data object Pass : PointerExclusion
    data object Drop : PointerExclusion
    /** Rebuild the packet with only [keep] (pointer indices, in order) and this action. */
    data class Rewrite(val actionMasked: Int, val actionIndex: Int, val keep: List<Int>) : PointerExclusion {
        val action: Int get() = actionMasked or (actionIndex shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
    }

    companion object {
        /**
         * The canvas must see a clean stream without the [excluded] pointer indices: their own
         * transitions vanish, and the first and last kept pointers become DOWN and UP.
         */
        fun resolve(actionMasked: Int, actionIndex: Int, pointerCount: Int, excluded: Set<Int>): PointerExclusion {
            if (excluded.none { it in 0 until pointerCount }) return Pass
            val keep = (0 until pointerCount).filter { it !in excluded }
            if (keep.isEmpty()) return Drop
            return when (actionMasked) {
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                    if (actionIndex in excluded) return Drop
                    val single = keep.size == 1
                    val action = when {
                        !single -> actionMasked
                        actionMasked == MotionEvent.ACTION_POINTER_DOWN -> MotionEvent.ACTION_DOWN
                        else -> MotionEvent.ACTION_UP
                    }
                    Rewrite(action, if (single) 0 else keep.indexOf(actionIndex), keep)
                }
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP -> if (actionIndex in excluded) Drop else Rewrite(actionMasked, 0, keep)
                else -> Rewrite(actionMasked, 0, keep)
            }
        }
    }
}

/**
 * Keeps contacts that start on an on-canvas control (the modifier key) out of the canvas: a
 * pointer is judged once, where it first appears, and stays excluded until it lifts, even when
 * it slides off the control.
 */
internal class ExcludedPointerFilter {
    private var judged: Map<Int, Boolean> = emptyMap()

    /** Runs [block] with the packet the canvas should see; returns [dropped] when nothing is left. */
    fun <T> filter(event: MotionEvent, excludedAt: (Float, Float) -> Boolean, dropped: T, block: (MotionEvent) -> T): T {
        val masked = event.actionMasked
        // Pointer ids are reused: forget ids no longer in the packet, and judge a landing pointer afresh.
        val ids = (0 until event.pointerCount).map(event::getPointerId)
        val landing = if (masked == MotionEvent.ACTION_DOWN || masked == MotionEvent.ACTION_POINTER_DOWN) event.getPointerId(event.actionIndex) else null
        val known = judged.filterKeys { it in ids && it != landing }
        judged = known + ids.filter { it !in known }
            .associateWith { id -> event.findPointerIndex(id).let { excludedAt(event.getX(it), event.getY(it)) } }
        val excluded = (0 until event.pointerCount).filterTo(mutableSetOf()) { judged[event.getPointerId(it)] == true }
        try {
            return when (val plan = PointerExclusion.resolve(masked, event.actionIndex, event.pointerCount, excluded)) {
                PointerExclusion.Pass -> block(event)
                PointerExclusion.Drop -> dropped
                is PointerExclusion.Rewrite -> {
                    val rewritten = rewrite(event, plan)
                    try { block(rewritten) } finally { rewritten.recycle() }
                }
            }
        } finally {
            when (masked) {
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> judged = emptyMap()
                MotionEvent.ACTION_POINTER_UP -> judged = judged - event.getPointerId(event.actionIndex)
            }
        }
    }

    fun reset() { judged = emptyMap() }

    private fun rewrite(event: MotionEvent, plan: PointerExclusion.Rewrite): MotionEvent {
        val keep = plan.keep
        // Keep raw coordinates: build in raw space, then move back by the event's own offset.
        val offsetX = event.rawX - event.x
        val offsetY = event.rawY - event.y
        val properties = Array(keep.size) { MotionEvent.PointerProperties().also { p -> event.getPointerProperties(keep[it], p) } }
        fun coords(history: Int?) = Array(keep.size) { slot ->
            MotionEvent.PointerCoords().also { c ->
                if (history == null) event.getPointerCoords(keep[slot], c) else event.getHistoricalPointerCoords(keep[slot], history, c)
                c.x += offsetX; c.y += offsetY
            }
        }
        val historySize = event.historySize
        val firstTime = if (historySize > 0) event.getHistoricalEventTime(0) else event.eventTime
        val result = MotionEvent.obtain(event.downTime, firstTime, plan.action, keep.size, properties, coords(if (historySize > 0) 0 else null),
            event.metaState, event.buttonState, event.xPrecision, event.yPrecision, event.deviceId, event.edgeFlags, event.source, event.flags)
        for (history in 1 until historySize) result.addBatch(event.getHistoricalEventTime(history), coords(history), event.metaState)
        if (historySize > 0) result.addBatch(event.eventTime, coords(null), event.metaState)
        result.offsetLocation(-offsetX, -offsetY)
        return result
    }
}
