package app.inkloom.ui

import app.inkloom.settings.AutoAction
import app.inkloom.settings.AutoActionStep

/**
 * A command the editor can run now. [selected] lights it in the quick palette; [swapped] shows its
 * other face (the eraser slot offers the brush back). Commands that are not [recordable] never
 * become auto action steps.
 */
internal class EditorCommand(
    val id: String,
    val enabled: () -> Boolean = { true },
    val selected: () -> Boolean = { false },
    val swapped: () -> Boolean = { false },
    val recordable: Boolean = true,
    val run: () -> Unit,
)

/** Runs commands by id. Every run is reported to [onRun] first, which is how auto actions record. */
internal class CommandRegistry(commands: List<EditorCommand>, private val onRun: (String) -> Unit = {}) {
    private val byId: Map<String, EditorCommand> = commands.associateBy(EditorCommand::id)

    val ids: Set<String> get() = byId.keys

    operator fun get(id: String): EditorCommand? = byId[id]

    fun isEnabled(id: String): Boolean = byId[id]?.enabled?.invoke() == true

    /** A command is running: what its code does is part of it, not a step of its own. */
    var running: Boolean = false
        private set

    /** Runs [id] if it is registered and enabled. */
    fun run(id: String): Boolean {
        val command = byId[id]?.takeIf { it.enabled() } ?: return false
        if (command.recordable) onRun(id)
        val outer = running
        running = true
        try { command.run() } finally { running = outer }
        return true
    }

    companion object {
        val EMPTY = CommandRegistry(emptyList())
    }
}

/** Calls back once the editor has taken in the step just run; [EditorSettle] waits on frames. */
internal fun interface StepPacer {
    /** Calls [next] when it is time to look again, or [giveUp] to drop the steps left. */
    fun then(next: () -> Unit, giveUp: () -> Unit)
}

/**
 * Replays auto actions step by step through [run]. Steps naming other auto actions are replaced
 * by those actions' steps, an action never inside itself, so one flat list plays in order.
 * Before each step the editor must be [settled]: a new layer has to exist before the step that
 * sets its blending mode. While it is not, [pacer] decides when to look again.
 */
internal class AutoActionPlayer(
    private val actions: () -> List<AutoAction>,
    private val settled: () -> Boolean = { true },
    private val pacer: StepPacer = StepPacer { next, _ -> next() },
    private val run: (String) -> Boolean,
) {
    private var queue: ArrayDeque<AutoActionStep>? = null

    /** Runs a step that carries recorded settings or asks for them; null runs every step by its id alone. */
    var runStep: ((AutoActionStep) -> Boolean)? = null

    val isPlaying: Boolean get() = queue != null

    /**
     * Plays [id] from its step [from]; returns how many steps ran before the first wait. Steps
     * switched off are passed over. A play started during another is ignored.
     */
    fun play(id: String, from: Int = 0): Int {
        if (queue != null) return 0
        val steps = flattened(id, emptyList(), from)
        if (steps.isEmpty()) return 0
        queue = ArrayDeque(steps)
        return advance()
    }

    private fun advance(): Int {
        var ran = 0
        while (true) {
            val steps = queue ?: return ran
            if (steps.isEmpty()) { queue = null; return ran }
            if (!settled()) { pacer.then({ advance() }, ::stop); return ran }
            val step = steps.removeFirst()
            val special = runStep.takeIf { step.settings != null || step.ask }
            if (special?.invoke(step) ?: run(step.id)) ran++
        }
    }

    /** Stops a replay that is waiting. */
    fun stop() { queue = null }

    private fun flattened(id: String, inside: List<String>, from: Int = 0): List<AutoActionStep> {
        if (id in inside) return emptyList()
        val all = actions()
        val action = all.firstOrNull { it.id == id } ?: return emptyList()
        val byCommand = all.associateBy { app.inkloom.settings.CommandCatalog.autoActionCommandId(it.id) }
        return action.playableSteps(from).flatMap { step -> byCommand[step.id]?.let { flattened(it.id, inside + id) } ?: listOf(step) }
    }
}
