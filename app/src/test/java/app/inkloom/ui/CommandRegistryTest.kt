package app.inkloom.ui

import app.inkloom.model.EditorTool
import app.inkloom.settings.AutoAction
import app.inkloom.settings.CommandCatalog
import app.inkloom.settings.QuickPaletteCommands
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
    private fun handlers(log: MutableList<String>, host: EditorCommandHost? = null) = EditorCommandHandlers(
        shortcut = { log += it.name }, chooseTool = { log += "tool:$it" }, tool = { EditorTool.ERASER }, panelActive = { false },
        pixelArt = { false }, canFlipCanvas = { false }, swapColors = { log += "swap" }, colorPanel = { log += "colors" },
        newFolder = { log += "folder" }, clearLayer = { log += "clear" }, layerComps = { log += "comps" },
        invertSelection = { log += "invert" }, fillSelection = { log += "fill" }, transform = { log += "transform" },
        flipCanvas = { log += "flip:$it" }, canvasOrientation = { log += "orientation" }, canvasSize = { log += "size" },
        filter = { log += "filter:$it" }, exportPdf = { log += "pdf" }, exportPage = { log += "page" }, exportPages = null,
        exportBundle = { log += "bundle" }, autoActions = { log += "dialog" }, playAutoAction = { id -> host?.play(id) },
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
            transform = {}, flipCanvas = {}, canvasOrientation = {}, canvasSize = {}, filter = {}, exportPdf = {}, exportPage = {},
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

    @Test fun `the player replays steps in order and stops self reference`() {
        val ran = mutableListOf<String>()
        var player: AutoActionPlayer? = null
        val actions = listOf(AutoAction("outer", "", listOf("x", "auto.inner", "y", "auto.outer")), AutoAction("inner", "", listOf("i1", "i2")))
        player = AutoActionPlayer({ actions }) { id ->
            ran += id
            if (id.startsWith("auto.")) player!!.play(id.removePrefix("auto.")) > 0 else true
        }
        assertEquals(3, player.play("outer"))
        assertEquals(listOf("x", "auto.inner", "i1", "i2", "y", "auto.outer"), ran)
        assertFalse(player.isPlaying)
        assertEquals(0, player.play("missing"))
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
        host.registry.run(CommandCatalog.filterId(2))
        host.registry.run(CommandCatalog.AUTO_ACTIONS)
        val steps = host.stopRecording()
        assertNull(host.recording)
        assertEquals(listOf("NEW_LAYER", CommandCatalog.CLEAR_LAYER, CommandCatalog.filterId(2)), steps)

        build(listOf(AutoAction("a", "A", steps)))
        log.clear()
        host.startRecording()
        assertTrue(host.registry.run(CommandCatalog.autoActionCommandId("a")))
        assertEquals("only the auto action itself is recorded", listOf("auto.a"), host.stopRecording())
        assertEquals(listOf("NEW_LAYER", "clear", "filter:2"), log)
    }

    @Test fun `registry shortcut commands reach the wrapped handler as taps`() {
        val log = mutableListOf<String>()
        val host = EditorCommandHost()
        host.shortcuts { log += "${it.action}:${it.phase}:${it.trigger}" }
        host.update(emptyList()) { onRun -> editorCommandRegistry(handlers(mutableListOf()).let { h ->
            EditorCommandHandlers(host::dispatch, h.chooseTool, h.tool, h.panelActive, h.pixelArt, h.canFlipCanvas, h.swapColors, h.colorPanel,
                h.newFolder, h.clearLayer, h.layerComps, h.invertSelection, h.fillSelection, h.transform, h.flipCanvas, h.canvasOrientation,
                h.canvasSize, h.filter, h.exportPdf, h.exportPage, h.exportPages, h.exportBundle, h.autoActions, h.playAutoAction)
        }, emptyList(), onRun) }
        host.startRecording()
        host.registry.run(ShortcutAction.REDO.name)
        assertEquals(listOf("REDO:PRESS:PRESS"), log)
        assertEquals("recorded once", listOf("REDO"), host.stopRecording())
    }
}
