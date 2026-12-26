package app.inkloom.ui

import app.inkloom.model.EditorTool
import app.inkloom.settings.AutoAction
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.QuickPaletteCommands
import app.inkloom.settings.RasterFilterPreset
import app.inkloom.settings.RasterFilterStep
import app.inkloom.settings.RasterFilterStepCodec
import app.inkloom.settings.ShortcutAction
import app.inkloom.settings.ShortcutActivation
import app.inkloom.settings.ShortcutPhase
import app.inkloom.settings.ShortcutTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRegistryTest {
    private fun handlers(log: MutableList<String>, host: EditorCommandHost? = null, target: EditorCommandTarget? = null) = EditorCommandHandlers(
        shortcut = { log += it.name }, chooseTool = { log += "tool:$it" }, tool = { EditorTool.ERASER }, panelActive = { false },
        pixelArt = { false }, canFlipCanvas = { false }, swapColors = { log += "swap" }, colorPanel = { log += "colors" },
        newFolder = { log += "folder" }, clearLayer = { log += "clear" }, layerComps = { log += "comps" },
        invertSelection = { log += "invert" }, fillSelection = { log += "fill" }, transform = { log += "transform" },
        flipCanvas = { log += "flip:$it" }, canvasOrientation = { log += "orientation" }, canvasSize = { log += "size" }, canvasFrame = { log += "frame" },
        filter = { log += "filter:$it" }, exportPdf = { log += "pdf" }, exportPage = { log += "page" }, exportPages = null,
        exportBundle = { log += "bundle" }, autoActions = { log += "dialog" }, playAutoAction = { id -> host?.play(id) }, target = target,
    )

    @Test fun `every catalog command and default slot is registered`() {
        val actions = listOf(AutoAction("a", "A"))
        val registry = editorCommandRegistry(handlers(mutableListOf()), actions) {}
        assertEquals(CommandCatalog.all(actions).map { it.id }.toSet(), registry.ids)
        assertTrue(QuickPaletteCommands.DEFAULT.all { registry[it] != null })
    }

    @Test fun `commands reuse the handlers and respect availability`() {
        val log = mutableListOf<String>()
        val registry = editorCommandRegistry(handlers(log), emptyList()) {}
        assertTrue(registry.run(ShortcutAction.UNDO.name))
        assertTrue(registry.run(CommandCatalog.ERASER))
        assertTrue(registry[CommandCatalog.ERASER]!!.swapped())
        assertTrue(registry.run(CommandCatalog.filterId(0)))
        assertFalse("canvas cannot flip here", registry.run(CommandCatalog.FLIP_CANVAS_HORIZONTAL))
        assertFalse("picture files have no page list", registry.run(CommandCatalog.EXPORT_PAGES))
        assertFalse("pixel filters need a pixel page", registry.isEnabled(CommandCatalog.filterId(app.inkloom.settings.RasterFilterPreset.FIRST_PIXEL_KIND)))
        assertFalse(registry.run("missing"))
        assertEquals(listOf("UNDO", "tool:PEN", "filter:0"), log)
    }

    @Test fun `the vertical view flip is a bindable command that lights while on`() {
        var flipped = false
        val registry = editorCommandRegistry(EditorCommandHandlers(
            shortcut = {}, chooseTool = {}, tool = { EditorTool.PEN }, panelActive = { false }, pixelArt = { false }, canFlipCanvas = { false },
            swapColors = {}, colorPanel = {}, newFolder = {}, clearLayer = {}, layerComps = {}, invertSelection = {}, fillSelection = {},
            transform = {}, flipCanvas = {}, canvasOrientation = {}, canvasSize = {}, canvasFrame = {}, filter = {}, exportPdf = {}, exportPage = {},
            exportPages = null, exportBundle = {}, autoActions = {}, playAutoAction = {},
            flipViewVertical = { flipped = !flipped }, viewFlippedVertically = { flipped },
        ), emptyList()) {}
        assertTrue(CommandCatalog.find(CommandCatalog.FLIP_VIEW_VERTICAL) != null)
        assertFalse(registry[CommandCatalog.FLIP_VIEW_VERTICAL]!!.selected())
        assertTrue(registry.run(CommandCatalog.FLIP_VIEW_VERTICAL))
        assertTrue(flipped)
        assertTrue(registry[CommandCatalog.FLIP_VIEW_VERTICAL]!!.selected())
    }

    @Test fun `runs are reported before they run, except those not recordable`() {
        val log = mutableListOf<String>()
        val registry = CommandRegistry(listOf(
            EditorCommand("a") { log += "ran a" },
            EditorCommand("b", recordable = false) { log += "ran b" },
            EditorCommand("c", enabled = { false }) { log += "ran c" },
        )) { log += "saw $it" }
        registry.run("a"); registry.run("b"); registry.run("c")
        assertEquals(listOf("saw a", "ran a", "ran b"), log)
    }

    @Test fun `the player replays nested actions as one list and never an action inside itself`() {
        val ran = mutableListOf<String>()
        val actions = listOf(AutoAction("outer", "", listOf("x", "auto.inner", "y", "auto.outer")), AutoAction("inner", "", listOf("i1", "i2")))
        val player = AutoActionPlayer({ actions }) { id -> ran += id; true }
        assertEquals(4, player.play("outer"))
        assertEquals(listOf("x", "i1", "i2", "y"), ran)
        assertFalse(player.isPlaying)
        assertEquals(0, player.play("missing"))
    }

    @Test fun `play starts at the chosen step and passes over steps switched off, in nested actions too`() {
        val ran = mutableListOf<String>()
        val actions = listOf(
            AutoAction("outer", "", listOf("x", "y", "auto.inner", "z"), skipped = setOf(1)),
            AutoAction("inner", "", listOf("i1", "i2", "i3"), skipped = setOf(1)),
        )
        val player = AutoActionPlayer({ actions }) { id -> ran += id; true }
        player.play("outer")
        assertEquals(listOf("x", "i1", "i3", "z"), ran)
        ran.clear()
        assertEquals(3, player.play("outer", from = 2))
        assertEquals("from the third step: the inner action whole, then the rest", listOf("i1", "i3", "z"), ran)
        ran.clear()
        assertEquals(0, player.play("outer", from = 9))
        assertTrue(ran.isEmpty())
    }

    @Test fun `a replayed step waits until the editor has taken in the one before`() {
        // New layer, Multiply, clip: the layer appears some frames later, and Multiply must land on it.
        var creating = false
        val frames = ArrayDeque<() -> Unit>()
        val ran = mutableListOf<String>()
        val steps = listOf(ShortcutAction.NEW_LAYER.name, CommandCatalog.blendId(app.inkloom.document.LayerBlendMode.MULTIPLY), CommandCatalog.CLIP_LAYER)
        val player = AutoActionPlayer({ listOf(AutoAction("a", "", steps)) }, settled = { !creating },
            pacer = SettlePacer({ !creating }, { frames += it })) { id -> ran += id; if (id == ShortcutAction.NEW_LAYER.name) creating = true; true }
        assertEquals(1, player.play("a"))
        repeat(3) { frames.removeFirst()() }
        assertEquals("nothing runs while the layer is being made", steps.take(1), ran)
        assertTrue(player.isPlaying)
        creating = false
        frames.removeFirst()()
        assertEquals("one settled frame is not enough: the page has yet to show the layer", steps.take(1), ran)
        frames.removeFirst()()
        assertEquals(steps, ran)
        assertFalse(player.isPlaying)
        assertTrue(frames.isEmpty())
    }

    @Test fun `a replay that never settles gives up instead of running the rest on the wrong layer`() {
        val frames = ArrayDeque<() -> Unit>()
        val ran = mutableListOf<String>()
        var stuck = false
        val player = AutoActionPlayer({ listOf(AutoAction("a", "", listOf("x", "y"))) }, settled = { !stuck },
            pacer = SettlePacer({ !stuck }, { frames += it }, limit = 5)) { id -> ran += id; stuck = true; true }
        player.play("a")
        while (frames.isNotEmpty()) frames.removeFirst()()
        assertEquals(listOf("x"), ran)
        assertFalse(player.isPlaying)
    }

    @Test fun `palette buttons become steps while recording, and a command or key that does the same is one step`() {
        val host = EditorCommandHost()
        val pressed = mutableListOf<String>()
        // The buttons' code reports what it did, whoever called it.
        val target = object : EditorCommandTarget {
            override fun run(id: String, editor: EditorCommandHandlers) { pressed += id; host.performed(id) }
            override fun enabled(id: String, editor: EditorCommandHandlers) = id != CommandCatalog.FLATTEN
            override fun selected(id: String, editor: EditorCommandHandlers) = id == CommandCatalog.LOCK_LAYER
        }
        host.update(emptyList()) { onRun -> editorCommandRegistry(handlers(mutableListOf(), host, target), emptyList(), onRun) }
        val keys = host.shortcuts { host.performed(it.action.name) }
        val multiply = CommandCatalog.blendId(app.inkloom.document.LayerBlendMode.MULTIPLY)
        host.startRecording()
        host.performed(ShortcutAction.NEW_LAYER.name)
        host.performed(multiply)
        host.performed(CommandCatalog.CLIP_LAYER)
        assertTrue(host.registry.run(CommandCatalog.CLIP_LAYER))
        keys(ShortcutActivation(ShortcutAction.NEW_LAYER, ShortcutPhase.PRESS, ShortcutTrigger.PRESS))
        assertFalse("the target says when a command is unavailable", host.registry.run(CommandCatalog.FLATTEN))
        assertEquals(listOf(ShortcutAction.NEW_LAYER.name, multiply, CommandCatalog.CLIP_LAYER, CommandCatalog.CLIP_LAYER, ShortcutAction.NEW_LAYER.name), host.stopRecording())
        assertEquals(listOf(CommandCatalog.CLIP_LAYER), pressed)
        assertTrue(host.registry[CommandCatalog.LOCK_LAYER]!!.selected())
        host.performed(CommandCatalog.CLIP_LAYER)
        assertNull("nothing is kept when not recording", host.recording)
    }

    @Test fun `without the editor's target its commands are listed but do nothing`() {
        val registry = editorCommandRegistry(handlers(mutableListOf()), emptyList()) {}
        assertTrue(CommandCatalog.targetCommands.all { registry[it.id] != null })
        assertFalse(registry.run(CommandCatalog.CLIP_LAYER))
    }

    @Test fun `the host records shortcut presses and commands in order, and replays them`() {
        val log = mutableListOf<String>()
        val host = EditorCommandHost()
        fun build(actions: List<AutoAction>) = host.update(actions) { onRun -> editorCommandRegistry(handlers(log, host), actions, onRun) }
        build(emptyList())
        val keys = host.shortcuts { log += "key:${it.action}:${it.phase}" }
        host.startRecording()
        keys(ShortcutActivation(ShortcutAction.NEW_LAYER, ShortcutPhase.PRESS, ShortcutTrigger.PRESS))
        keys(ShortcutActivation(ShortcutAction.HAND_TOOL, ShortcutPhase.PRESS, ShortcutTrigger.HOLD))
        keys(ShortcutActivation(ShortcutAction.HAND_TOOL, ShortcutPhase.RELEASE, ShortcutTrigger.HOLD))
        keys(ShortcutActivation(ShortcutAction.COMMAND, ShortcutPhase.PRESS, ShortcutTrigger.PRESS, CommandCatalog.CLEAR_LAYER))
        // Opening a filter is not a step; applying it is, with the values applied.
        host.registry.run(CommandCatalog.filterId(2))
        host.filterApplied(RasterFilterPreset(kind = 2, strength = 3f), visibleCopy = false)
        host.registry.run(CommandCatalog.AUTO_ACTIONS)
        val (steps, values) = host.stopRecordingWithSettings()
        assertNull(host.recording)
        assertEquals(listOf("NEW_LAYER", CommandCatalog.CLEAR_LAYER, CommandCatalog.filterId(2)), steps)
        assertEquals(3f, RasterFilterStepCodec.decode(values[2])!!.preset.strength)

        host.applyFilter = { log += "applied:${it.kind}:${it.strength}"; true }
        build(listOf(AutoAction("a", "A", steps, settings = values)))
        log.clear()
        host.startRecording()
        assertTrue(host.registry.run(CommandCatalog.autoActionCommandId("a")))
        assertEquals("only the auto action itself is recorded", listOf("auto.a"), host.stopRecording())
        assertEquals("the filter replays its values without its dialog", listOf("NEW_LAYER", "clear", "applied:2:3.0"), log)
    }

    @Test fun `a filter step with change settings on opens its dialog with the recorded values and waits for it`() {
        val log = mutableListOf<String>()
        val host = EditorCommandHost(nextFrame = { log += "wait" })
        val values = mapOf(0 to RasterFilterStepCodec.encode(RasterFilterStep(RasterFilterPreset(kind = 2, strength = 3f))))
        val actions = listOf(AutoAction("a", "A", listOf(CommandCatalog.filterId(2), CommandCatalog.CLEAR_LAYER), settings = values, asking = setOf(0)))
        host.applyFilter = { log += "applied"; true }
        host.update(actions) { onRun -> editorCommandRegistry(handlers(log, host), actions, onRun) }
        host.play("a")
        assertEquals("the dialog opened; the next step waits", listOf("filter:2", "wait"), log)
        assertEquals(3f, host.filterStepValues?.strength)
        host.filterDialogClosed()
        assertNull(host.filterStepValues)
    }

    @Test fun `registry shortcut commands reach the wrapped handler as taps`() {
        val log = mutableListOf<String>()
        val host = EditorCommandHost()
        host.shortcuts { log += "${it.action}:${it.phase}:${it.trigger}" }
        host.update(emptyList()) { onRun -> editorCommandRegistry(handlers(mutableListOf()).let { h ->
            EditorCommandHandlers(host::dispatch, h.chooseTool, h.tool, h.panelActive, h.pixelArt, h.canFlipCanvas, h.swapColors, h.colorPanel,
                h.newFolder, h.clearLayer, h.layerComps, h.invertSelection, h.fillSelection, h.transform, h.flipCanvas, h.canvasOrientation,
                h.canvasSize, h.canvasFrame, h.filter, h.exportPdf, h.exportPage, h.exportPages, h.exportBundle, h.autoActions, h.playAutoAction)
        }, emptyList(), onRun) }
        host.startRecording()
        host.registry.run(ShortcutAction.REDO.name)
        assertEquals(listOf("REDO:PRESS:PRESS"), log)
        assertEquals("recorded once", listOf("REDO"), host.stopRecording())
    }
}
