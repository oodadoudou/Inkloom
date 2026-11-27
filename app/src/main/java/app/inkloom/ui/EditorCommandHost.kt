package app.inkloom.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.settings.AutoAction
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutActivation
import app.inkloom.settings.ShortcutPhase
import app.inkloom.settings.ShortcutTrigger

/**
 * Keeps the editor's command registry across compositions, with the auto action recorder and
 * player. The canvas's shortcut handler is registered here so commands can run shortcut actions.
 */
@Stable
internal class EditorCommandHost(nextFrame: (() -> Unit) -> Unit = ::onNextFrame) {
    private var shortcutHandler: (ShortcutActivation) -> Unit = {}
    private var autoActions: List<AutoAction> = emptyList()
    /** Whether the editor has taken in the last step: nothing publishing, the current layer on the page. */
    var settled: () -> Boolean = { true }
    private val player = AutoActionPlayer({ autoActions }, { settled() }, SettlePacer({ settled() }, nextFrame)) { registry.run(it) }
    private var handlingShortcut = false

    var registry: CommandRegistry = CommandRegistry.EMPTY
        private set

    var autoActionsOpen by mutableStateOf(false)

    /** The auto action set the dialog shows; a recording joins it. */
    var autoActionSet by mutableStateOf(app.inkloom.settings.AutoActions.DEFAULT_SET)

    /** The drawing colour and the brushes, for Quick Access buttons; the editor's command wiring sets them. */
    var currentColor: () -> Int = { 0 }
    var setColor: (Int) -> Unit = {}
    var brushes: () -> List<app.inkloom.model.ImportedBrush> = { emptyList() }
    var selectBrush: (app.inkloom.model.ImportedBrush) -> Unit = {}

    /** The steps recorded so far, or null when not recording. */
    var recording by mutableStateOf<List<String>?>(null)
        private set

    /** Replaces the registry with one built from [build], which receives the recorder. */
    fun update(actions: List<AutoAction>, build: (onRun: (String) -> Unit) -> CommandRegistry) {
        autoActions = actions
        registry = build(::record)
    }

    /**
     * Wraps the canvas's shortcut handler: a [ShortcutAction.COMMAND] key runs its command through
     * the registry; other tapped keys are recorded and handled as before.
     */
    fun shortcuts(handler: (ShortcutActivation) -> Unit): (ShortcutActivation) -> Unit {
        shortcutHandler = handler
        return { activation ->
            if (activation.action == ShortcutAction.COMMAND) {
                if (activation.phase == ShortcutPhase.PRESS) activation.command?.let(registry::run)
            } else {
                if (activation.phase == ShortcutPhase.PRESS && activation.trigger == ShortcutTrigger.PRESS) record(activation.action.name)
                val outer = handlingShortcut
                handlingShortcut = true
                try { handler(activation) } finally { handlingShortcut = outer }
            }
        }
    }

    /**
     * A palette button did what command [id] does. While recording it becomes a step, unless a
     * command or shortcut is doing it, which is already one.
     */
    fun performed(id: String) {
        if (!registry.running && !handlingShortcut) record(id)
    }

    /** Runs [action] as a tapped shortcut. */
    fun dispatch(action: ShortcutAction) = shortcutHandler(ShortcutActivation(action, ShortcutPhase.PRESS, ShortcutTrigger.PRESS))

    /** Plays an auto action from step [from], passing over its switched-off steps. */
    fun play(autoActionId: String, from: Int = 0): Int = player.play(autoActionId, from)

    fun startRecording() { recording = emptyList() }

    /** Ends recording and returns the steps. */
    fun stopRecording(): List<String> = recording.orEmpty().also { recording = null }

    private fun record(id: String) {
        val steps = recording ?: return
        if (!player.isPlaying) recording = steps + id
    }
}
