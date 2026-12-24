package app.inkloom.engine.v5.runtime

/**
 * Keeps a stroke going while the pen rests on the page and so sends nothing: its last report is
 * repeated until the stabilizer, which trails the pen, has brought the line to where the pen is.
 * [after] runs a block on the input thread, that of every other call, some milliseconds later.
 */
class RestingPen(
    private val after: (Long, () -> Unit) -> Unit,
    private val nanoTime: () -> Long = System::nanoTime,
    private val repeat: (RawDocumentSample) -> Unit,
) {
    private var last: RawDocumentSample? = null
    private var reportedAt = 0L
    private var settleMillis = 0L
    private var waiting = false

    /** A stroke whose line needs [settleMillis] of rest to reach the pen. */
    fun begin(settleMillis: Long) {
        last = null
        this.settleMillis = settleMillis
    }

    fun report(sample: RawDocumentSample) {
        last = sample
        reportedAt = nanoTime()
        waitFor(QUIET_MILLIS)
    }

    fun end() { last = null }

    private fun waitFor(millis: Long) {
        if (waiting) return
        waiting = true
        after(millis) { waiting = false; check() }
    }

    private fun check() {
        val sample = last ?: return
        val rested = nanoTime() - reportedAt
        val millis = rested / 1_000_000L
        if (millis < QUIET_MILLIS) return waitFor(QUIET_MILLIS - millis)
        val time = sample.eventTimeNanos + rested
        repeat(sample.copy(eventTimeNanos = time, enqueuedTimeNanos = time, resting = true))
        if (millis <= settleMillis) waitFor(FRAME_MILLIS)
    }

    private companion object {
        /** Longer than the gap between two input batches of a moving pen, even with a frame dropped. */
        const val QUIET_MILLIS = 40L
        const val FRAME_MILLIS = 16L
    }
}
