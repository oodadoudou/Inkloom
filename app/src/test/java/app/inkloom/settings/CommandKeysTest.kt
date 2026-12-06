package app.inkloom.settings

import android.view.KeyEvent
import app.inkloom.document.LayerAdjustmentKind
import app.inkloom.document.LayerBlendMode
import app.inkloom.document.LayerMaskCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** CSP's default keys, from its manual's Tool Shortcuts, Menu Shortcuts and Optional Shortcuts pages. */
class CommandKeysTest {
    private fun key(code: Int, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false, bindings: List<ShortcutBinding> = DefaultShortcutResolver.defaultBindings) =
        DefaultShortcutResolver.resolveBinding(ShortcutChord(code, ctrl, alt, shift), bindings)?.let(CommandShortcuts::commandOf)

    @Test fun `a fresh install has CSP's tool and colour keys`() {
        assertEquals(ShortcutAction.SELECT_TOOL.name, key(KeyEvent.KEYCODE_M))
        assertEquals("O is the Object tool, no longer a second Selection key", CommandCatalog.OBJECT_TOOL, key(KeyEvent.KEYCODE_O))
        assertEquals(CommandCatalog.AUTO_SELECT_TOOL, key(KeyEvent.KEYCODE_W))
        assertEquals(CommandCatalog.FILL_OR_GRADIENT_TOOL, key(KeyEvent.KEYCODE_G))
        assertEquals(CommandCatalog.CORRECT_LINE_TOOL, key(KeyEvent.KEYCODE_Y))
        assertEquals("X switches main and sub, as CSP's file", ExtraCommandCatalog.CHANGE_CURRENT_COLOR, key(KeyEvent.KEYCODE_X))
        assertEquals(CommandCatalog.TRANSPARENT_COLOR, key(KeyEvent.KEYCODE_C))
    }

    @Test fun `a fresh install has CSP's menu keys`() {
        assertEquals(CommandCatalog.TRANSFORM, key(KeyEvent.KEYCODE_T, ctrl = true))
        assertEquals(CommandCatalog.FREE_TRANSFORM, key(KeyEvent.KEYCODE_T, ctrl = true, shift = true))
        assertEquals(CommandCatalog.tonalId(LayerAdjustmentKind.HUE_SATURATION), key(KeyEvent.KEYCODE_U, ctrl = true))
        assertEquals(CommandCatalog.tonalId(LayerAdjustmentKind.INVERT), key(KeyEvent.KEYCODE_I, ctrl = true))
        assertEquals(CommandCatalog.INVERT_SELECTION, key(KeyEvent.KEYCODE_I, ctrl = true, shift = true))
        assertEquals(CommandCatalog.INVERT_SELECTION, key(KeyEvent.KEYCODE_F7, shift = true))
        assertEquals(CommandCatalog.RESELECT, key(KeyEvent.KEYCODE_D, ctrl = true, shift = true))
        assertEquals(CommandCatalog.FILL_SELECTION, key(KeyEvent.KEYCODE_DEL, alt = true))
        assertEquals(CommandCatalog.FILL_SELECTION, key(KeyEvent.KEYCODE_FORWARD_DEL, alt = true))
        assertEquals(CommandCatalog.CLEAR_OUTSIDE, key(KeyEvent.KEYCODE_DEL, shift = true))
        assertEquals(CommandCatalog.GROUP_LAYERS, key(KeyEvent.KEYCODE_G, ctrl = true))
        assertEquals(CommandCatalog.UNGROUP_LAYERS, key(KeyEvent.KEYCODE_G, ctrl = true, shift = true))
        assertEquals(CommandCatalog.CLIP_LAYER, key(KeyEvent.KEYCODE_G, ctrl = true, alt = true))
        assertEquals(ShortcutAction.MERGE_LAYER_DOWN.name, key(KeyEvent.KEYCODE_E, ctrl = true))
        assertEquals(CommandCatalog.MERGE_SELECTED, key(KeyEvent.KEYCODE_E, alt = true, shift = true))
        assertEquals(CommandCatalog.MERGE_VISIBLE, key(KeyEvent.KEYCODE_E, ctrl = true, shift = true))
        assertEquals(CommandCatalog.RULER_BAR, key(KeyEvent.KEYCODE_R, ctrl = true))
        assertEquals(CommandCatalog.SNAP_TO_RULER, key(KeyEvent.KEYCODE_1, ctrl = true))
        assertEquals(CommandCatalog.SNAP_TO_SPECIAL_RULER, key(KeyEvent.KEYCODE_2, ctrl = true))
        assertEquals(CommandCatalog.SNAP_TO_GRID, key(KeyEvent.KEYCODE_3, ctrl = true))
    }

    @Test fun `a saved list from before CSP's View keys takes them but keeps the keys its owner changed`() {
        val ctrl2 = ShortcutChord(KeyEvent.KEYCODE_2, ctrl = true)
        val saved = LegacyShortcutImport.defaultsBeforeSnapKeys.filterNot { DefaultShortcutResolver.sameInput(it.chord, ctrl2) } +
            ShortcutBinding(ShortcutAction.FIT_WIDTH, ctrl2)
        val migrated = LegacyShortcutImport.migrated(saved)
        assertEquals(CommandCatalog.RULER_BAR, key(KeyEvent.KEYCODE_R, ctrl = true, bindings = migrated))
        assertEquals(CommandCatalog.SNAP_TO_RULER, key(KeyEvent.KEYCODE_1, ctrl = true, bindings = migrated))
        assertEquals(ShortcutAction.FIT_WIDTH.name, key(KeyEvent.KEYCODE_2, ctrl = true, bindings = migrated))
        assertEquals(CommandCatalog.SNAP_TO_GRID, key(KeyEvent.KEYCODE_3, ctrl = true, bindings = migrated))
        assertEquals("an untouched list becomes today's defaults", DefaultShortcutResolver.defaultBindings,
            LegacyShortcutImport.migrated(LegacyShortcutImport.defaultsBeforeSnapKeys))
    }

    @Test fun `no key is given to two commands and every key names a real command`() {
        val global = DefaultShortcutResolver.defaultBindings.filter { it.deviceDescriptor == null }
        global.forEachIndexed { index, binding ->
            assertNotNull(CommandShortcuts.commandOf(binding), CommandCatalog.find(CommandShortcuts.commandOf(binding)))
            assertTrue("${binding.chord} is bound twice",
                global.drop(index + 1).none { DefaultShortcutResolver.sameInput(it.chord, binding.chord) })
        }
    }

    @Test fun `defaults saved before the command keys become today's`() {
        val former = LegacyShortcutImport.defaultsBeforeCommandKeys
        assertEquals("O picked Selection then", ShortcutAction.SELECT_TOOL.name, key(KeyEvent.KEYCODE_O, bindings = former))
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrateLegacyDefaults(former))
    }

    @Test fun `a customised profile keeps its keys and gains the free ones`() {
        val mine = ShortcutBinding(ShortcutAction.UNDO, ShortcutChord(KeyEvent.KEYCODE_X))
        val custom = LegacyShortcutImport.defaultsBeforeCommandKeys.filterNot { it.action == ShortcutAction.HAND_TOOL } + mine
        assertEquals("not a former default list", custom, LegacyShortcutImport.migrateLegacyDefaults(custom))
        val migrated = LegacyShortcutImport.withCommandKeys(custom)
        // O, [ and ], , and ., U, B and Ctrl+1 / 2 / 3 were still the old defaults, so they become CSP's; everything else is kept as it was.
        val standardKeys = setOf(KeyEvent.KEYCODE_O, KeyEvent.KEYCODE_LEFT_BRACKET, KeyEvent.KEYCODE_RIGHT_BRACKET, KeyEvent.KEYCODE_COMMA, KeyEvent.KEYCODE_PERIOD,
            KeyEvent.KEYCODE_U, KeyEvent.KEYCODE_B)
        val standardCtrlKeys = setOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3)
        assertTrue("nothing else the profile had is lost", migrated.containsAll(custom.filterNot {
            it.chord.keyCode in standardKeys && !it.chord.ctrl && !it.chord.alt || it.chord.keyCode in standardCtrlKeys && it.chord.ctrl && !it.chord.shift && !it.chord.alt }))
        assertEquals("X stays the user's", ShortcutAction.UNDO.name, key(KeyEvent.KEYCODE_X, bindings = migrated))
        assertEquals(CommandCatalog.TRANSPARENT_COLOR, key(KeyEvent.KEYCODE_C, bindings = migrated))
        assertEquals(CommandCatalog.GROUP_LAYERS, key(KeyEvent.KEYCODE_G, ctrl = true, bindings = migrated))
        assertEquals("O and M both still picked Selection: O becomes Object", CommandCatalog.OBJECT_TOOL, key(KeyEvent.KEYCODE_O, bindings = migrated))
        assertEquals("removed keys stay removed", null, key(KeyEvent.KEYCODE_H, bindings = migrated))
        assertEquals("running it again changes nothing", migrated, LegacyShortcutImport.withCommandKeys(migrated))
    }

    @Test fun `an O the user chose stays`() {
        val onlyO = LegacyShortcutImport.defaultsBeforeCommandKeys.filterNot { it.action == ShortcutAction.SELECT_TOOL && it.chord.keyCode == KeyEvent.KEYCODE_M }
        assertEquals(ShortcutAction.SELECT_TOOL.name, key(KeyEvent.KEYCODE_O, bindings = LegacyShortcutImport.withCommandKeys(onlyO)))
        val eyedropperOnO = CommandShortcuts.bind(LegacyShortcutImport.defaultsBeforeCommandKeys, ShortcutAction.EYEDROPPER_TOOL.name, ShortcutChord(KeyEvent.KEYCODE_O))
        assertEquals(ShortcutAction.EYEDROPPER_TOOL.name, key(KeyEvent.KEYCODE_O, bindings = LegacyShortcutImport.withCommandKeys(eyedropperOnO)))
    }

    @Test fun `a command key can be unbound and gets its default back`() {
        val unbound = CommandShortcuts.unbind(DefaultShortcutResolver.defaultBindings, CommandCatalog.CLEAR_OUTSIDE)
        assertEquals(null, key(KeyEvent.KEYCODE_DEL, shift = true, bindings = unbound))
        val stolen = CommandShortcuts.bind(unbound, CommandCatalog.FLATTEN, ShortcutChord(KeyEvent.KEYCODE_DEL, shift = true))
        val restored = CommandShortcuts.restoreDefaults(stolen, CommandCatalog.CLEAR_OUTSIDE)
        assertEquals(CommandCatalog.CLEAR_OUTSIDE, key(KeyEvent.KEYCODE_DEL, shift = true, bindings = restored))
        assertEquals(CommandCatalog.CLEAR_OUTSIDE, key(KeyEvent.KEYCODE_FORWARD_DEL, shift = true, bindings = restored))
    }

    @Test fun `every menu command a palette button runs is in the catalog`() {
        val ids = listOf(
            CommandCatalog.CLIP_LAYER, CommandCatalog.LOCK_LAYER, CommandCatalog.LOCK_TRANSPARENT, CommandCatalog.REFERENCE_LAYER, CommandCatalog.DRAFT_LAYER,
            CommandCatalog.GROUP_LAYERS, CommandCatalog.UNGROUP_LAYERS, CommandCatalog.DUPLICATE_LAYER, CommandCatalog.MERGE_SELECTED, CommandCatalog.MERGE_VISIBLE,
            CommandCatalog.FLATTEN, CommandCatalog.TRANSFER_TO_LOWER, CommandCatalog.SELECTION_FROM_LAYER, CommandCatalog.LAYER_OPACITY_UP, CommandCatalog.LAYER_OPACITY_DOWN,
            CommandCatalog.EXPAND_SELECTION, CommandCatalog.FEATHER_SELECTION, CommandCatalog.RESELECT, CommandCatalog.QUICK_MASK, CommandCatalog.COLOR_RANGE,
            CommandCatalog.CLEAR_OUTSIDE, CommandCatalog.FREE_TRANSFORM, CommandCatalog.TRANSFORM, CommandCatalog.ROTATE_CANVAS_CLOCKWISE,
            CommandCatalog.ROTATE_CANVAS_COUNTERCLOCKWISE, CommandCatalog.ROTATE_CANVAS_180, CommandCatalog.TRANSPARENT_COLOR,
            ShortcutAction.TOGGLE_RULER.name, ShortcutAction.TOGGLE_GRID_SNAP.name, ShortcutAction.TOGGLE_ALIGNMENT_GUIDES.name,
            // "Brightness to opacity" is filter kind 13 in the filter list.
            CommandCatalog.filterId(13),
        ) + LayerAdjustmentKind.entries.filter { it in RasterFilterPreset.TONAL_KINDS }.map(CommandCatalog::tonalId) +
            LayerBlendMode.entries.map(CommandCatalog::blendId) +
            listOf(LayerMaskCommand.CREATE_MASK_SELECTION, LayerMaskCommand.TOGGLE_ENABLED, LayerMaskCommand.APPLY, LayerMaskCommand.DELETE).map(CommandCatalog::maskId)
        ids.forEach { assertNotNull(it, CommandCatalog.find(it)) }
        assertEquals("ids are unique", CommandCatalog.all().size, CommandCatalog.all().map(CommandSpec::id).toSet().size)
        assertEquals(LayerBlendMode.MULTIPLY, CommandCatalog.blendMode(CommandCatalog.blendId(LayerBlendMode.MULTIPLY)))
        assertEquals(LayerMaskCommand.APPLY, CommandCatalog.maskCommand(CommandCatalog.maskId(LayerMaskCommand.APPLY)))
    }
}

/** / and K as shortcut entries, and the migration of stored and imported lists. */
class ViewToolKeysTest {
    private fun key(code: Int, bindings: List<ShortcutBinding> = DefaultShortcutResolver.defaultBindings) =
        DefaultShortcutResolver.resolveBinding(ShortcutChord(code), bindings)?.let(CommandShortcuts::commandOf)

    @Test fun `a fresh install picks Zoom on slash and Move layer on K, beside H and R`() {
        assertEquals(ShortcutAction.ZOOM_VIEW_TOOL.name, key(KeyEvent.KEYCODE_SLASH))
        assertEquals(ShortcutTrigger.PRESS, DefaultShortcutResolver.resolveBinding(ShortcutChord(KeyEvent.KEYCODE_SLASH))!!.trigger)
        assertEquals(CommandCatalog.MOVE_LAYER_TOOL, key(KeyEvent.KEYCODE_K))
        assertEquals(ShortcutAction.HAND_TOOL.name, key(KeyEvent.KEYCODE_H))
        assertEquals(ShortcutAction.ROTATE_VIEW_TOOL.name, key(KeyEvent.KEYCODE_R))
        assertNotNull(CommandCatalog.find(CommandCatalog.MOVE_LAYER_TOOL))
    }

    @Test fun `stored lists gain the two keys where they are free`() {
        val former = LegacyShortcutImport.defaultsBeforeViewToolKeys
        assertEquals(null, key(KeyEvent.KEYCODE_K, former))
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrated(former))
        assertEquals("older defaults too", DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrated(LegacyShortcutImport.defaultsBeforeCommandKeys))
        val kTaken = CommandShortcuts.bind(former.filterNot { it.action == ShortcutAction.HAND_TOOL }, ShortcutAction.UNDO.name, ShortcutChord(KeyEvent.KEYCODE_K))
        val migrated = LegacyShortcutImport.migrated(kTaken)
        assertEquals("the user's K stays", ShortcutAction.UNDO.name, key(KeyEvent.KEYCODE_K, migrated))
        assertEquals(ShortcutAction.ZOOM_VIEW_TOOL.name, key(KeyEvent.KEYCODE_SLASH, migrated))
    }

    @Test fun `an imported profile from before gains the keys and one exported today is taken as it is`() {
        val custom = LegacyShortcutImport.defaultsBeforeCommandKeys.filterNot { it.action == ShortcutAction.HAND_TOOL }
        val exported = ShortcutProfileCodec.encode(custom).toString(Charsets.UTF_8)
        val today = ShortcutProfileCodec.decode(exported.encodeToByteArray()).getOrThrow()
        assertEquals("exported today: nothing is added back", custom, today)
        val old = exported.replace(Regex("\"defaults\"\\s*:\\s*${LegacyShortcutImport.DEFAULTS_VERSION}"), "\"defaults\": 3")
        assertTrue("the file names its defaults version", old != exported)
        val imported = ShortcutProfileCodec.decode(old.encodeToByteArray()).getOrThrow()
        assertEquals(CommandCatalog.MOVE_LAYER_TOOL, key(KeyEvent.KEYCODE_K, imported))
        assertEquals(CommandCatalog.TRANSPARENT_COLOR, key(KeyEvent.KEYCODE_C, imported))
        assertEquals("removed keys stay removed", null, key(KeyEvent.KEYCODE_H, imported))
        val unversioned = old.replace(Regex("\"defaults\"\\s*:\\s*3\\s*,"), "")
        assertEquals(imported, ShortcutProfileCodec.decode(unversioned.encodeToByteArray()).getOrThrow())
    }
}

/** The keys made exactly CSP's: [ and ], U and B cycling, D, 0 and Ctrl+B. */
class ExactKeysTest {
    private fun key(code: Int, ctrl: Boolean = false, bindings: List<ShortcutBinding> = DefaultShortcutResolver.defaultBindings) =
        DefaultShortcutResolver.resolveBinding(ShortcutChord(code, ctrl = ctrl), bindings)?.let(CommandShortcuts::commandOf)

    @Test fun `a fresh install has CSP's bracket, cycling and layer keys`() {
        assertEquals("[ steps down the Brush Size presets", ExtraCommandCatalog.SIZE_PREVIOUS, key(KeyEvent.KEYCODE_LEFT_BRACKET))
        assertEquals(ExtraCommandCatalog.SIZE_NEXT, key(KeyEvent.KEYCODE_RIGHT_BRACKET))
        assertEquals("opacity keeps Ctrl+[ and Ctrl+]", ShortcutAction.OPACITY_DECREASE.name, key(KeyEvent.KEYCODE_LEFT_BRACKET, ctrl = true))
        assertEquals(CommandCatalog.FIGURE_CYCLE_TOOL, key(KeyEvent.KEYCODE_U))
        assertEquals(CommandCatalog.BRUSH_CYCLE_TOOL, key(KeyEvent.KEYCODE_B))
        assertEquals(ShortcutAction.PEN_OR_PENCIL_GROUP.name, key(KeyEvent.KEYCODE_P))
        assertEquals(CommandCatalog.SELECT_LAYER_TOOL, key(KeyEvent.KEYCODE_D))
        assertEquals(CommandCatalog.REFER_MULTIPLE, key(KeyEvent.KEYCODE_0))
        assertEquals(CommandCatalog.LAYER_COLOR, key(KeyEvent.KEYCODE_B, ctrl = true))
        assertEquals("Ctrl+D and Ctrl+0 are still theirs", ShortcutAction.DESELECT.name, key(KeyEvent.KEYCODE_D, ctrl = true))
        assertEquals(ShortcutAction.FIT_PAGE.name, key(KeyEvent.KEYCODE_0, ctrl = true))
    }

    @Test fun `the defaults from before become today's`() {
        val former = LegacyShortcutImport.defaultsBeforeExactKeys
        assertEquals("] was the smaller brush then", ShortcutAction.BRUSH_SIZE_DECREASE.name, key(KeyEvent.KEYCODE_RIGHT_BRACKET, bindings = former))
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrated(former))
        assertEquals(DefaultShortcutResolver.defaultBindings, LegacyShortcutImport.migrated(LegacyShortcutImport.defaultsBeforeViewToolKeys))
    }

    @Test fun `a customised profile's untouched brackets swap and brackets the user set stay`() {
        val custom = LegacyShortcutImport.defaultsBeforeExactKeys.filterNot { it.action == ShortcutAction.HAND_TOOL }
        val migrated = LegacyShortcutImport.migrated(custom)
        assertEquals(ExtraCommandCatalog.SIZE_PREVIOUS, key(KeyEvent.KEYCODE_LEFT_BRACKET, bindings = migrated))
        assertEquals(ExtraCommandCatalog.SIZE_NEXT, key(KeyEvent.KEYCODE_RIGHT_BRACKET, bindings = migrated))
        assertEquals(CommandCatalog.FIGURE_CYCLE_TOOL, key(KeyEvent.KEYCODE_U, bindings = migrated))
        assertEquals(CommandCatalog.SELECT_LAYER_TOOL, key(KeyEvent.KEYCODE_D, bindings = migrated))
        assertEquals("running it again changes nothing", migrated, LegacyShortcutImport.migrated(migrated))

        // The user moved "smaller" to F5: ] is free of it, [ still means larger. Their pair is their choice.
        val rebound = CommandShortcuts.bind(custom, ShortcutAction.BRUSH_SIZE_DECREASE.name, ShortcutChord(KeyEvent.KEYCODE_F5))
        val kept = LegacyShortcutImport.migrated(rebound)
        assertEquals(ShortcutAction.BRUSH_SIZE_DECREASE.name, key(KeyEvent.KEYCODE_F5, bindings = kept))
        assertEquals("[ stays larger, as they left it", ShortcutAction.BRUSH_SIZE_INCREASE.name, key(KeyEvent.KEYCODE_LEFT_BRACKET, bindings = kept))

        // U given to another command, and D already taken: both stay the user's.
        val own = CommandShortcuts.bind(CommandShortcuts.bind(custom, ShortcutAction.UNDO.name, ShortcutChord(KeyEvent.KEYCODE_U)), ShortcutAction.REDO.name, ShortcutChord(KeyEvent.KEYCODE_D))
        val ownKept = LegacyShortcutImport.migrated(own)
        assertEquals(ShortcutAction.UNDO.name, key(KeyEvent.KEYCODE_U, bindings = ownKept))
        assertEquals(ShortcutAction.REDO.name, key(KeyEvent.KEYCODE_D, bindings = ownKept))
    }
}
