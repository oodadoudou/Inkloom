package app.inkloom.ui

import app.inkloom.settings.AutoAction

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

    /** Runs [id] if it is registered and enabled. */
    fun run(id: String): Boolean {
        val command = byId[id]?.takeIf { it.enabled() } ?: return false
        if (command.recordable) onRun(id)
        command.run()
        return true
    }

    companion object {
        val EMPTY = CommandRegistry(emptyList())
    }
}

/**
 * Replays auto actions step by step through [run]. A step naming an auto action already playing
 * is skipped, so an action that contains itself cannot loop.
 */
internal class AutoActionPlayer(private val actions: () -> List<AutoAction>, private val run: (String) -> Boolean) {
    private var playing: List<String> = emptyList()

    val isPlaying: Boolean get() = playing.isNotEmpty()

    /** Plays [id]; returns how many steps ran. */
    fun play(id: String): Int {
        val action = actions().firstOrNull { it.id == id } ?: return 0
        if (id in playing) return 0
        playing = playing + id
        try {
            return action.steps.count(run)
        } finally {
            playing = playing - id
        }
    }
}
