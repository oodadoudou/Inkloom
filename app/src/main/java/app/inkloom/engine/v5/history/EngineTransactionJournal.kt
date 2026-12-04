package app.inkloom.engine.v5.history

/** What one undo step did, named in the History palette. */
enum class HistoryStep {
    EDIT, STROKE, ERASE, FILL, GRADIENT, BLEND, LIQUIFY, TRANSFORM, SELECTION, PASTE, DELETE, VECTOR, RULER, MASK, LAYER, FILTER,
    PAPER, PAGE,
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
)

class EngineTransactionJournal(capacity: Int = DEFAULT_CAPACITY) {
    private val undo = ArrayDeque<EngineTransaction>()
    private val redo = ArrayDeque<EngineTransaction>()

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
     * CSP's Undo interval between actions, in nanoseconds: the same tool's next step within this
     * long of the last joins it as one undo step. 0 keeps every step apart.
     */
    var mergeWithinNanos: Long = 0L
    private var lastKey: Any? = null
    private var lastRecordedAt = Long.MIN_VALUE

    /** Records [edit]; [key] names the tool that made it, [nowNanos] when. */
    @Synchronized
    fun record(edit: EngineTransaction, key: Any? = null, nowNanos: Long = System.nanoTime()) {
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
            ))
            return
        }
        undo.addLast(edit)
        val released = trimmed() + redo
        redo.clear()
        released.forEach(::release)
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
    }

    private fun release(edit: EngineTransaction) = edit.dispose()

    companion object {
        const val DEFAULT_CAPACITY = 100
        const val MINIMUM_CAPACITY = 10
        const val MAXIMUM_CAPACITY = 200
    }
}
