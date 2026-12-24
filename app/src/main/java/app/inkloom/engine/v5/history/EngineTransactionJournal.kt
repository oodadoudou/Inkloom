package app.inkloom.engine.v5.history

/** What one undo step did, named in the History palette. */
enum class HistoryStep {
    EDIT, STROKE, ERASE, FILL, GRADIENT, BLEND, LIQUIFY, TRANSFORM, SELECTION, PASTE, DELETE, VECTOR, RULER, MASK, LAYER, FILTER,
    PAPER, PAGE,
    /** An infinite canvas grew around the work: undone and redone together with the step before it. */
    GROWTH,
}

/**
 * The journal as the History palette shows it: every held step oldest first, and [position] steps
 * of them applied. Steps from [position] on are undone and come back with redo.
 */
data class HistoryList(val steps: List<HistoryStep>, val position: Int) {
    companion object { val EMPTY = HistoryList(emptyList(), 0) }
}

/** One chronological undo entry over authoritative V5 document state. */
class EngineTransaction(
    val undo: () -> Unit,
    val redo: () -> Unit,
    val dispose: () -> Unit = {},
    val step: HistoryStep = HistoryStep.EDIT,
) {
    /** Pixel tiles this step keeps, as the journal measured them when it was recorded. */
    internal var heldBytes: Long = 0L
}

/**
 * The undo history. Besides [capacity] steps it holds at most [maxHistoryBytes] of pixel tiles,
 * as [liveBytes] counts them: on a big canvas each full-layer step keeps megabytes of tiles, so
 * the oldest steps give way before the history runs the app out of memory.
 */
class EngineTransactionJournal(
    capacity: Int = DEFAULT_CAPACITY,
    private val maxHistoryBytes: Long = Runtime.getRuntime().maxMemory() / HEAP_SHARE,
    private val liveBytes: () -> Long = { app.inkloom.engine.v5.surface.PixelTileTransactionRecord.liveRetainedBytes },
) {
    private val undo = ArrayDeque<EngineTransaction>()
    private val redo = ArrayDeque<EngineTransaction>()
    /** [liveBytes] after the last step was recorded or released: what the next step adds is measured from here. */
    private var measuredBytes = liveBytes()

    /** How many undo steps are kept; lowering it releases the oldest steps at once. */
    var capacity: Int = capacity.coerceIn(MINIMUM_CAPACITY, MAXIMUM_CAPACITY)
        set(value) {
            val released = synchronized(this) {
                field = value.coerceIn(MINIMUM_CAPACITY, MAXIMUM_CAPACITY)
                trimmed()
            }
            released.forEach(::release)
        }

    /**
     * Undo interval between actions, in nanoseconds: the same tool's next step within this
     * long of the last joins it as one undo step. 0 keeps every step apart.
     */
    var mergeWithinNanos: Long = 0L
    private var lastKey: Any? = null
    private var lastRecordedAt = Long.MIN_VALUE

    /** Records [edit]; [key] names the tool that made it, [nowNanos] when. */
    @Synchronized
    fun record(edit: EngineTransaction, key: Any? = null, nowNanos: Long = System.nanoTime()) {
        edit.heldBytes = (liveBytes() - measuredBytes).coerceAtLeast(0L)
        val previous = undo.lastOrNull()
        val joins = mergeWithinNanos > 0L && previous != null && redo.isEmpty() && key != null && key == lastKey &&
            previous.step == edit.step && nowNanos - lastRecordedAt in 0..mergeWithinNanos
        lastKey = key; lastRecordedAt = nowNanos
        if (joins && previous != null) {
            undo.removeLast()
            undo.addLast(EngineTransaction(
                undo = { edit.undo(); previous.undo() },
                redo = { previous.redo(); edit.redo() },
                dispose = { previous.dispose(); edit.dispose() },
                step = edit.step,
            ).also { it.heldBytes = previous.heldBytes + edit.heldBytes })
            trimToMemory()
            return
        }
        undo.addLast(edit)
        val released = trimmed() + redo
        redo.clear()
        released.forEach(::release)
        trimToMemory()
    }

    /**
     * Releases the oldest steps while the tiles the steps hold pass [maxHistoryBytes]; the newest
     * step always stays. Tiles held outside the history (a preview, a leak) are not counted.
     */
    private fun trimToMemory() {
        var held = undo.sumOf { it.heldBytes }
        while (held > maxHistoryBytes && undo.size > 1) {
            val oldest = undo.removeFirst()
            held -= oldest.heldBytes
            lostOldest = true
            release(oldest)
        }
        measuredBytes = liveBytes()
    }

    private fun trimmed(): List<EngineTransaction> {
        val released = mutableListOf<EngineTransaction>()
        while (undo.size > capacity) released += undo.removeFirst()
        if (released.isNotEmpty()) lostOldest = true
        return released
    }

    /** Whether steps fell off the old end since the last [clear], so undoing everything no longer reaches that point. */
    @Volatile var lostOldest: Boolean = false
        private set

    /**
     * Undoes the newest step. An infinite canvas's growth goes back together with the step before
     * it, so one undo takes back the work and the room it made. Growth with no work before it (a new
     * canvas filling the window) stays. False when there is nothing to undo.
     */
    fun undoStep(): Boolean = replaying {
        if (onlyGrowthLeft()) return@replaying false
        val edit = takeUndo() ?: return@replaying false
        edit.undo()
        if (edit.step == HistoryStep.GROWTH) {
            while (peekUndoStep() == HistoryStep.GROWTH) takeUndo()?.undo()
            takeUndo()?.undo()
        }
        true
    }

    @Synchronized private fun onlyGrowthLeft() = undo.all { it.step == HistoryStep.GROWTH }

    /** Whether undone steps wait to be redone. */
    val canRedo: Boolean @Synchronized get() = redo.isNotEmpty()

    /** Whether steps are being undone or redone right now, rather than made. */
    @Volatile var isReplaying: Boolean = false
        private set

    private inline fun replaying(work: () -> Boolean): Boolean {
        isReplaying = true
        try { return work() } finally { isReplaying = false }
    }

    /** Redoes the next step and the growth that followed it. False when there is nothing to redo. */
    fun redoStep(): Boolean = replaying {
        val edit = takeRedo() ?: return@replaying false
        edit.redo()
        while (peekRedoStep() == HistoryStep.GROWTH) takeRedo()?.redo()
        true
    }

    /** The step undo would take next, or null. */
    @Synchronized fun peekUndoStep(): HistoryStep? = undo.lastOrNull()?.step

    /** The step redo would take next, or null. */
    @Synchronized fun peekRedoStep(): HistoryStep? = redo.lastOrNull()?.step

    @Synchronized
    fun takeUndo(): EngineTransaction? = undo.removeLastOrNull()?.also(redo::addLast)

    @Synchronized
    fun takeRedo(): EngineTransaction? = redo.removeLastOrNull()?.also(undo::addLast)

    /** Undo and redo steps currently held. */
    val size: Int @Synchronized get() = undo.size + redo.size

    /** Every held step, oldest first, and how many of them are applied. */
    @Synchronized
    fun list(): HistoryList = HistoryList(undo.map(EngineTransaction::step) + redo.reversed().map(EngineTransaction::step), undo.size)

    @Synchronized
    fun clear() {
        // Clear ownership before invoking disposal callbacks. A callback may synchronously close
        // a raster checkpoint or re-enter editor teardown; iterating the live deque used to throw
        // ConcurrentModificationException and crash Activity destruction.
        val released = undo.toList() + redo.toList()
        undo.clear()
        redo.clear()
        lostOldest = false
        released.forEach(::release)
        measuredBytes = liveBytes()
    }

    private fun release(edit: EngineTransaction) = edit.dispose()

    companion object {
        const val DEFAULT_CAPACITY = 100
        const val MINIMUM_CAPACITY = 10
        const val MAXIMUM_CAPACITY = 200
        /** The history's tiles may take this share (1/n) of the app's heap. */
        private const val HEAP_SHARE = 3L
    }
}
