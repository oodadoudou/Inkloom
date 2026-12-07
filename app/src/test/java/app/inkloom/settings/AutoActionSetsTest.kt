package app.inkloom.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoActionSetsTest {
    private val recorded = listOf(AutoAction("a", "Ink", listOf("x", "y", "z")), AutoAction("b", "Flat", listOf("auto.a", "w")))

    @Test fun `actions recorded before sets are in the default set and survive a reload`() {
        val old = """[{"id":"a","name":"Ink","steps":["x","y","z"]},{"id":"b","name":"Flat","steps":["auto.a","w"]}]"""
        val actions = AutoActionCodec.decode(old)
        assertEquals(recorded, actions)
        val sets = AutoActions.sets(AutoActionCodec.decodeSets(null), actions, "Default")
        assertEquals(listOf(AutoActionSet(AutoActions.DEFAULT_SET, "Default")), sets)
        assertEquals(actions, AutoActions.inSet(actions, AutoActions.DEFAULT_SET))
        assertEquals(actions, AutoActionCodec.decode(AutoActionCodec.encode(actions)))
    }

    @Test fun `sets and switched off steps survive preferences`() {
        val actions = listOf(AutoAction("a", "Ink", listOf("x", "y", "z"), skipped = setOf(1), set = "lines"), AutoAction("b", "Flat", listOf("w")))
        val sets = listOf(AutoActionSet("lines", "Line art"), AutoActionSet(AutoActions.DEFAULT_SET, "Mine"))
        assertEquals(actions, AutoActionCodec.decode(AutoActionCodec.encode(actions)))
        assertEquals(sets, AutoActionCodec.decodeSets(AutoActionCodec.encodeSets(sets)))
        assertEquals("the default set leads, under its new name", listOf("Mine", "Line art"), AutoActions.sets(sets, actions, "Default").map { it.name })
        assertEquals("a set only an action names is still listed", listOf(AutoActions.DEFAULT_SET, "lost"),
            AutoActions.sets(emptyList(), listOf(AutoAction("c", "", set = "lost")), "Default").map { it.id })
    }

    @Test fun `a switched off step is passed over and play can start at a step`() {
        val action = AutoActions.toggledStep(AutoAction("a", "", listOf("x", "y", "z", "w")), 1)
        assertEquals(listOf("x", "z", "w"), action.playable())
        assertEquals(listOf("z", "w"), action.playable(from = 2))
        assertEquals("starting on a step that is off starts at the next", listOf("z", "w"), action.playable(from = 1))
        assertEquals(listOf("x", "y", "z", "w"), AutoActions.toggledStep(action, 1).playable())
    }

    @Test fun `removing a step keeps the other switches on their steps`() {
        val action = AutoAction("a", "", listOf("x", "y", "z", "w"), skipped = setOf(1, 3))
        val removed = AutoActions.withoutStep(action, 0)
        assertEquals(listOf("y", "z", "w"), removed.steps)
        assertEquals("y and w stay off", listOf("z"), removed.playable())
        assertEquals(listOf("x", "z"), AutoActions.withoutStep(action, 1).playable())
        assertEquals("a blank step dropped on load takes its switch with it", listOf("x"),
            AutoActions.normalize(listOf(AutoAction("a", "", listOf("x", " ", "z"), skipped = setOf(1, 2)))).single().playable())
    }

    @Test fun `deleting a set deletes its actions and the default set stays`() {
        val actions = recorded + AutoAction("c", "Tone", listOf("t"), set = "tones")
        val sets = listOf(AutoActionSet("tones", "Tones"))
        val (leftSets, leftActions) = AutoActions.withoutSet(sets, actions, "tones")
        assertTrue(leftSets.isEmpty())
        assertEquals(recorded, leftActions)
        assertEquals(sets to actions, AutoActions.withoutSet(sets, actions, AutoActions.DEFAULT_SET))
    }

    @Test fun `deleting a set or an action drops the steps that ran its actions`() {
        // "Flat" runs "Tone" from another set, then "w" with recorded settings that must stay with it.
        val flat = AutoAction("b", "Flat", listOf("auto.c", "w"), settings = mapOf(1 to "{}"), skipped = setOf(1))
        val actions = listOf(flat, AutoAction("c", "Tone", listOf("t"), set = "tones"))
        val left = AutoActions.withoutSet(listOf(AutoActionSet("tones", "Tones")), actions, "tones").second.single()
        assertEquals(listOf("w"), left.steps)
        assertEquals(mapOf(0 to "{}"), left.settings)
        assertEquals(setOf(0), left.skipped)
        assertEquals(listOf("w"), AutoActions.without(actions, "c").single().steps)
    }

    @Test fun `a set exports to a file and imports back as a new set beside the old`() {
        val bytes = AutoActionSetFile.encode("Line art", recorded.map { it.copy(set = "lines", skipped = if (it.id == "a") setOf(2) else emptySet()) })
        val file = AutoActionSetFile.decode(bytes).getOrThrow()
        assertEquals("Line art", file.name)
        var next = 0
        val merged = AutoActions.withImported(recorded, file.actions, "imported") { "new-${next++}" }
        assertEquals("the actions already there are untouched", recorded, merged.take(2))
        val imported = AutoActions.inSet(merged, "imported")
        assertEquals(listOf("Ink", "Flat"), imported.map { it.name })
        assertEquals("ids are fresh", emptySet<String>(), imported.map { it.id }.toSet().intersect(setOf("a", "b")))
        assertEquals("a step that plays another action of the file follows it", listOf(CommandCatalog.autoActionCommandId(imported[0].id), "w"), imported[1].steps)
        assertEquals("switched off steps come along", listOf("x", "y"), imported[0].playable())
    }

    @Test fun `files that are not auto action sets are refused`() {
        assertTrue(AutoActionSetFile.decode(ByteArray(0)).isFailure)
        assertTrue(AutoActionSetFile.decode("""{"format":"inkloom-shortcuts","version":1,"actions":[]}""".toByteArray()).isFailure)
        assertTrue(AutoActionSetFile.decode("""{"format":"inkloom-auto-actions","version":9,"actions":[{"id":"a","steps":["x"]}]}""".toByteArray()).isFailure)
        assertTrue("an empty set", AutoActionSetFile.decode("""{"format":"inkloom-auto-actions","version":1,"actions":[]}""".toByteArray()).isFailure)
        assertTrue(AutoActionSetFile.decode(ByteArray(AutoActionSetFile.MAX_FILE_BYTES + 1) { ' '.code.toByte() }).isFailure)
    }
}

class QuickAccessSetsTest {
    private fun ids(value: QuickAccess) = value.shown.items.map { it.value }

    @Test fun `a fresh install has one set of commands that all exist`() {
        val access = QuickAccess()
        assertEquals(1, access.sets.size)
        assertTrue(access.shown.items.isNotEmpty())
        assertTrue(access.shown.items.all { it.kind == QuickAccessItem.Kind.COMMAND && CommandCatalog.find(it.value) != null })
    }

    @Test fun `buttons are added once, removed and moved by dragging`() {
        var access = QuickAccess(listOf(QuickAccessSet("s", "1")))
        listOf("a", "b", "c", "a").forEach { access = QuickAccessSets.withItem(access, QuickAccessItem.command(it)) }
        assertEquals(listOf("a", "b", "c"), ids(access))
        access = QuickAccessSets.withItem(QuickAccessSets.withItem(access, QuickAccessItem.SEPARATOR), QuickAccessItem.SEPARATOR)
        assertEquals("separators repeat", 5, access.shown.items.size)
        assertEquals(listOf("c", "a", "b", "", ""), ids(QuickAccessSets.moved(access, 2, 0)))
        assertEquals(listOf("b", "c", "a", "", ""), ids(QuickAccessSets.moved(access, 0, 2)))
        assertEquals("a drop outside changes nothing", access, QuickAccessSets.moved(access, 0, 9))
        assertEquals(listOf("a", "c", "", ""), ids(QuickAccessSets.withoutItem(access, 1)))
    }

    @Test fun `a colour and a brush are buttons too`() {
        val access = QuickAccessSets.withItem(QuickAccessSets.withItem(QuickAccess(listOf(QuickAccessSet("s", "1"))), QuickAccessItem.color(0xFF336699.toInt())), QuickAccessItem.brush("pen-1"))
        assertEquals(0xFF336699.toInt(), access.shown.items[0].argb)
        assertEquals(QuickAccessItem.Kind.BRUSH, access.shown.items[1].kind)
        assertEquals("the same colour is not added twice", access, QuickAccessSets.withItem(access, QuickAccessItem.color(0xFF336699.toInt())))
    }

    @Test fun `sets are added, shown, renamed and deleted, and one always stays`() {
        var access = QuickAccessSets.withItem(QuickAccess(listOf(QuickAccessSet("s", "1"))), QuickAccessItem.command("a"))
        access = QuickAccessSets.withSet(access, "t", QuickAccessSets.nextName(access))
        assertEquals("a new set is shown, named by the next number", "2", access.shown.name)
        access = QuickAccessSets.withItem(access, QuickAccessItem.command("b"))
        assertEquals("buttons go to the set shown", listOf(listOf("a"), listOf("b")), access.sets.map { set -> set.items.map { it.value } })
        access = QuickAccessSets.renamed(access, "Ink")
        assertEquals(listOf("1", "Ink"), access.sets.map { it.name })
        assertEquals("s", QuickAccessSets.shown(access, "s").shown.id)
        access = QuickAccessSets.withoutShown(access)
        assertEquals(listOf("s"), access.sets.map { it.id })
        assertEquals("the last set stays", access, QuickAccessSets.withoutShown(access))
    }

    @Test fun `sets, the one shown and the view survive preferences, and bad data falls back`() {
        var access = QuickAccessSets.withSet(QuickAccess(), "t", "Ink")
        access = QuickAccessSets.withItem(QuickAccessSets.withItem(QuickAccessSets.withItem(access, QuickAccessItem.color(0x80112233.toInt())), QuickAccessItem.SEPARATOR), QuickAccessItem.brush("b"))
        access = access.copy(list = true)
        assertEquals(access, QuickAccessCodec.decode(QuickAccessCodec.encode(access)))
        assertEquals(QuickAccess(), QuickAccessCodec.decode(null))
        assertEquals(QuickAccess(), QuickAccessCodec.decode("not json"))
        val broken = QuickAccessCodec.decode("""{"current":"gone","sets":[{"id":"s","name":"1","items":[{"kind":"COLOR","value":"zz"},{"kind":"WHAT"},{"kind":"COMMAND","value":"a"}]}]}""")
        assertEquals("s", broken.current)
        assertEquals(listOf("a"), ids(broken))
    }
}

class QuickAccessPersistenceTest {
    @Test fun `quick access sets and auto action sets survive a backup, and old backups use defaults`() {
        var access = QuickAccessSets.withSet(QuickAccess(), "ink", "Ink")
        access = QuickAccessSets.withItem(QuickAccessSets.withItem(access, QuickAccessItem.command(CommandCatalog.CLIP_LAYER)), QuickAccessItem.color(0xFF102030.toInt())).copy(list = true)
        val settings = AppSettings(quickAccess = access, autoActionSets = listOf(AutoActionSet("lines", "Line art")),
            autoActions = listOf(AutoAction("a", "Inks", listOf("NEW_LAYER", CommandCatalog.CLIP_LAYER), skipped = setOf(1), set = "lines")))
        val restored = AppSettingsBackupCodec.decode(AppSettingsBackupCodec.encode(settings)).getOrThrow().settings
        assertEquals(access, restored.quickAccess)
        assertEquals(settings.autoActionSets, restored.autoActionSets)
        assertEquals(settings.autoActions, restored.autoActions)
        val old = """{"format":"inkloom-app-settings","version":1,"settings":{"autoActions":[{"id":"a","name":"Inks","steps":["NEW_LAYER"]}]}}""".encodeToByteArray()
        val defaults = AppSettingsBackupCodec.decode(old).getOrThrow().settings
        assertEquals(QuickAccess(), defaults.quickAccess)
        assertTrue(defaults.autoActionSets.isEmpty())
        assertEquals("an action from before sets is in the default set", AutoActions.DEFAULT_SET, defaults.autoActions.single().set)
    }

    @Test fun `a saved layout gains the two palettes closed, and the workspace presets keep their docks`() {
        val added = setOf(EditorPanel.QUICK_ACCESS, EditorPanel.INFORMATION)
        val current = EditorPanelLayout()
        val older = current.copy(floating = current.floating.filterNot { window -> EditorPanelLayouts.members(window.node).any { it in added } }, open = setOf(EditorPanel.LAYERS))
        val upgraded = EditorPanelLayouts.withAllPanels(older)
        assertEquals("the user's windows are kept", older.floating, upgraded.floating.take(older.floating.size))
        assertEquals(added, upgraded.floating.drop(older.floating.size).flatMap { EditorPanelLayouts.members(it.node) }.toSet())
        assertEquals("they arrive closed", setOf(EditorPanel.LAYERS), upgraded.open)
        listOf(BuiltInWorkspace.TWO_COLUMN, BuiltInWorkspace.PHOTOSHOP, BuiltInWorkspace.PROCREATE).forEach { workspace ->
            val layout = BuiltInWorkspaces.snapshot(workspace).layout
            assertTrue("$workspace lists them", (layout.floating.flatMap { EditorPanelLayouts.members(it.node) }).containsAll(added))
            assertTrue("$workspace opens neither", layout.open.none { it in added })
            assertTrue("$workspace docks neither", EditorPanelLayouts.members(layout.dock).none { it in added })
        }
    }
}
