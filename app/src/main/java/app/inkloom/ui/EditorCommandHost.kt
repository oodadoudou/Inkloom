package app.inkloom.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.inkloom.settings.AutoAction
import app.inkloom.settings.AutoActionStep
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.RasterFilterPreset
import app.inkloom.settings.RasterFilterStep
import app.inkloom.settings.RasterFilterStepCodec
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutActivation
import app.inkloom.settings.ShortcutPhase
import app.inkloom.settings.ShortcutTrigger

/**
 * Keeps the editor's command registry across compositions, with the auto action recorder and
 * player. The canvas's shortcut handler is registered here so commands can run shortcut actions.
 */
@Stable
internal class EditorCommandHost(private val nextFrame: (() -> Unit) -> Unit = ::onNextFrame) {
    private var shortcutHandler: (ShortcutActivation) -> Unit = {}
    private var autoActions: List<AutoAction> = emptyList()
    /** Whether the editor has taken in the last step: nothing publishing, the current layer on the page. */
    var settled: () -> Boolean = { true }
    /** A step's dialog is open for its settings ("change settings"); the replay waits until it closes. */
    private var awaitingDialog = false
    private val pacer = SettlePacer({ settled() }, nextFrame)
    private val player = AutoActionPlayer({ autoActions }, { settled() && !awaitingDialog }, StepPacer(::waitThen)) { registry.run(it) }
        .also { it.runStep = ::runStep }

    /** While a step's dialog is open the replay waits as long as the user takes; then for the editor to settle. */
    private fun waitThen(next: () -> Unit, giveUp: () -> Unit) {
        if (awaitingDialog) nextFrame { waitThen(next, giveUp) } else pacer.then(next, giveUp)
    }

    /** Applies a filter to the current layers without its dialog, as Apply would; false when it cannot. The editor's wiring sets it. */
    var applyFilter: (RasterFilterPreset) -> Boolean = { false }

    /** The values a replayed filter step opens its dialog with, while that dialog is open. */
    var filterStepValues by mutableStateOf<RasterFilterPreset?>(null)
        private set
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
    /** The Layer menu items, for the layer palette's menus; the editor's command wiring sets them. */
    var layerMenu: LayerMenuActions = LayerMenuActions.NONE
    /** Whether the timeline plays; the Animation commands and the timeline dialog share it. */
    val animationPlay = AnimationPlayState()
    /** The Animation commands, for the canvas's Light table tool; the editor's command wiring sets them. */
    var animation: AnimationCommands = AnimationCommands.NONE

    /** The steps recorded so far, or null when not recording. */
    var recording by mutableStateOf<List<String>?>(null)
        private set
    /** Settings recorded with the steps, by step index. */
    private var recordedSettings: Map<Int, String> = emptyMap()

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

    /** An auto action is playing (Batch process waits for it before the next page). */
    val autoActionPlaying: Boolean get() = player.isPlaying

    fun startRecording() { recording = emptyList(); recordedSettings = emptyMap() }

    /** Ends recording and returns the steps. */
    fun stopRecording(): List<String> = stopRecordingWithSettings().first

    /** Ends recording and returns the steps with the settings recorded for them, by step index. */
    fun stopRecordingWithSettings(): Pair<List<String>, Map<Int, String>> =
        (recording.orEmpty() to recordedSettings).also { recording = null; recordedSettings = emptyMap() }

    /**
     * A filter or tonal correction was applied from its dialog with [preset]: while recording it
     * becomes a step that carries these values: a dialog's settings are recorded with it.
     */
    fun filterApplied(preset: RasterFilterPreset, visibleCopy: Boolean) =
        record(CommandCatalog.filterId(preset.normalized().kind), RasterFilterStepCodec.encode(RasterFilterStep(preset, visibleCopy)))

    /** The filter dialog closed, applied or not; a replay waiting on it goes on. */
    fun filterDialogClosed() { awaitingDialog = false; filterStepValues = null }

    private fun record(id: String, settings: String? = null) {
        val steps = recording ?: return
        if (player.isPlaying) return
        if (settings != null) recordedSettings = recordedSettings + (steps.size to settings)
        recording = steps + id
    }

    /**
     * A step with recorded settings plays them without its dialog; one whose "change settings"
     * switch is on, or that only its dialog can do, opens the dialog with them and holds the replay.
     */
    private fun runStep(step: AutoActionStep): Boolean {
        if (CommandCatalog.filterCommands.none { it.id == step.id }) return registry.run(step.id)
        val filter = RasterFilterStepCodec.decode(step.settings)
        if (filter != null && !step.ask && filter.replaysWithoutDialog) return applyFilter(filter.preset)
        filterStepValues = filter?.preset
        awaitingDialog = true
        return registry.run(step.id).also { opened -> if (!opened) filterDialogClosed() }
    }
}
