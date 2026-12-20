package app.inkloom.settings

import app.inkloom.brushpresetv5.BrushInPlaceEdit
import app.inkloom.importer.BrushPackCodec
import app.inkloom.model.BrushFormat
import app.inkloom.model.ImportedBrush
import app.inkloom.model.SystemBrushCatalog
import app.inkloom.ui.deletableWith
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BrushTreeTest {
    private val names = BrushTreeNames("基本", "我的笔刷", "基本", "颜料混合", "二值", "更多") { group -> if (group == "Pencil") "铅笔" else group }
    private val system = SystemBrushCatalog.brushes
    private val factoryGroups = listOf(SystemBrushCatalog.PAINT_BLEND_GROUP, "Pen", "Pencil", "Brush", "Erasers", "Airbrush")
    private fun brush(id: String, group: String = "") = system.first().copy(id = id, name = "Brush $id", groupName = group, format = BrushFormat.INKLOOM)

    /** A 1.0.2 library: two libraries with groups and a nested folder, one loose brush and an empty group the user made. */
    private val imported = listOf(
        brush("w1", "Watercolours/Wet"), brush("w2", "Watercolours/Wet"), brush("w3", "Watercolours/Dry"),
        brush("i1", "Inks"), brush("i2", "Inks/Fine/Extra fine"), brush("loose"),
    )
    private val registered = listOf("Sketching")

    private fun BrushTree.names(id: String) = find(id)!!.children.map { it.name }
    private val kinds = BrushTreeMigration.KINDS.map { it.first }
    private fun BrushTree.child(parentId: String, name: String) = find(parentId)!!.children.single { it.name == name }

    @Test fun aNamedGroupMakesOneCategoryAndGrowsItWhereverItIs() {
        val start = BrushTreeMigration.build("", system, emptyList(), emptyList(), names, factoryGroups)
        val (made, _) = start.placeGroup(BrushTree.MINE, listOf(listOf("Line art") to "a", listOf("Line art") to "b", listOf("Line art", "Rough") to "c"))
        val art = made.child(BrushTree.MINE, "Line art")
        assertEquals(listOf("a", "b"), art.brushIds)
        assertEquals("folders inside the group stay inside it", listOf("c"), art.children.single().brushIds)
        val (inside, _) = made.placeGroup(art.id, listOf(listOf("Line art") to "d"))
        assertEquals("with the category itself open", listOf("a", "b", "d"), inside.find(art.id)!!.brushIds)
        val (elsewhere, _) = made.placeGroup(BrushTree.BASIC, listOf(listOf("line ART") to "e"))
        assertEquals("with another tab open", listOf("a", "b", "e"), elsewhere.find(art.id)!!.brushIds)
        val factory = start.find(BrushTree.BASIC)!!.children.first { it.brushIds.isNotEmpty() }
        val (mine, _) = start.placeGroup(BrushTree.MINE, listOf(listOf(factory.name) to "f"))
        assertEquals("a factory category of the same name is left alone", listOf("f"), mine.child(BrushTree.MINE, factory.name).brushIds)
    }

    @Test fun aLibraryFromBeforeThePagesBecomesLibrariesUnderMyBrushes() {
        val tree = BrushTreeMigration.build("", system, imported, registered, names, factoryGroups)
        assertEquals("the tabs: Basic first, My brushes last", listOf(BrushTree.BASIC, BrushTree.MINE), tree.tops.map { it.id })
        assertEquals("each library and the empty group, in their order", listOf("Sketching", "Watercolours", "Inks"), tree.names(BrushTree.MINE))
        val watercolours = tree.child(BrushTree.MINE, "Watercolours")
        assertEquals("its groups in their order", listOf("Wet", "Dry"), watercolours.children.map { it.name })
        assertEquals(listOf("w1", "w2"), watercolours.children[0].brushIds)
        val inks = tree.child(BrushTree.MINE, "Inks")
        assertEquals("a brush right in the library sits in it", listOf("i1"), inks.brushIds)
        assertEquals("deeper folders stay sub-categories", listOf("i2"), inks.children.single().children.single().brushIds)
        assertEquals("a brush with no group sits in My brushes", listOf("loose"), tree.find(BrushTree.MINE)!!.brushIds)
        assertTrue("nothing is left out", imported.all { tree.locate(it.id) != null })
        assertEquals("Basic holds a sub-category per kind, then More", kinds + "更多", tree.names(BrushTree.BASIC))
        assertEquals(listOf("system-everyday-pencil"), tree.child(BrushTree.BASIC, "pencil").brushIds)
        assertEquals("blur and smudge share one", listOf("system-everyday-blur", "system-everyday-smudge"), tree.child(BrushTree.BASIC, "blur").brushIds)
        assertEquals(BrushPages.BINARY_IDS, tree.child(BrushTree.BASIC, "binary").brushIds)
        val more = tree.child(BrushTree.BASIC, "更多")
        assertTrue("every factory group under More, named in the user's language", "铅笔" in more.children.map { it.name })
        assertTrue("the everyday set is not repeated under More", more.children.none { it.name == SystemBrushCatalog.EVERYDAY_GROUP })
        assertTrue("the brushes like the everyday ones stay under More", "system-hb-pencil" in tree.child(more.id, "铅笔").brushIds)
        assertTrue("every factory brush is somewhere", system.filterNot { it.hidden }.all { tree.locate(it.id) != null })
    }

    @Test fun theFirstPagesBuildBecomeTabsAndBasicAndTheFlatPageItsLibraries() {
        val pages = BrushPages(listOf(
            BrushPage("Basic", BrushPages.BASIC_IDS.take(3)),
            BrushPage("Paint mixing", listOf("system-fluid-brush")),
            BrushPage("我的笔刷", imported.map { it.id } + "system-g-pen"),
            BrushPage("Sketch", listOf("w3", "system-hb-pencil")),
            BrushPage("Binary", BrushPages.BINARY_IDS),
        ), current = 3)
        val text = BrushPages.encode(pages)
        val tree = BrushTreeMigration.build(text, system, imported, registered, names, factoryGroups)
        assertEquals("the user's page is a tab between Basic and My brushes", listOf("基本", "Sketch", "我的笔刷"), tree.tops.map { it.name })
        assertEquals(listOf("w3", "system-hb-pencil"), tree.tops[1].brushIds)
        assertEquals("the page shown stays shown", tree.tops[1].id, tree.open)
        assertEquals("changed factory pages keep their names and brushes after the kinds; Binary as it came adds nothing",
            kinds + listOf("Basic", "Paint mixing", "更多"), tree.names(BrushTree.BASIC))
        assertEquals(BrushPages.BASIC_IDS.take(3), tree.child(BrushTree.BASIC, "Basic").brushIds)
        assertEquals("a factory brush put on My brushes stays there", listOf("system-g-pen", "loose"), tree.find(BrushTree.MINE)!!.brushIds)
        assertEquals("the flat page's brushes go back to their libraries", listOf("Sketching", "Watercolours", "Inks"), tree.names(BrushTree.MINE))
        assertEquals("the saved pages are only read", text, BrushPages.encode(pages))
    }

    @Test fun aTreeSavedBeforeTheKindsGetsThemOnceAtTheTopOfBasic() {
        val shown = system.mapTo(mutableSetOf()) { it.id }
        val old = BrushTree(listOf(
            BrushCategory(BrushTree.BASIC, "基本", children = listOf(BrushCategory("basic/page-0", "基本", listOf("system-g-pen")))),
            BrushCategory("t", "Mine too", listOf("w1")),
            BrushCategory(BrushTree.MINE, "我的笔刷", listOf("loose")),
        ), schema = 1)
        val upgraded = BrushTreeMigration.upgrade(old, names, shown)
        assertEquals("the kinds come first, what was there stays after them", kinds + "基本", upgraded.names(BrushTree.BASIC))
        assertEquals(listOf("system-g-pen"), upgraded.child(BrushTree.BASIC, "基本").brushIds)
        assertEquals("the user's tabs are untouched", old.tops.drop(1), upgraded.tops.drop(1))
        assertEquals(BrushTree.SCHEMA, upgraded.schema)
        assertSame("a tree that has them is left alone", upgraded, BrushTreeMigration.upgrade(upgraded, names, shown))
        val trimmed = upgraded.delete(BrushTreeMigration.kindId("effect"))
        assertSame("a kind the user deleted does not come back", trimmed, BrushTreeMigration.upgrade(trimmed, names, shown))
    }

    @Test fun theEverydayBrushesLightTheirToolButtons() {
        fun kind(id: String) = BrushToolKinds.of(SystemBrushCatalog.byId(id)!!, emptyMap())
        assertEquals(BrushToolKind.PENCIL, kind("system-everyday-pencil"))
        assertEquals(BrushToolKind.AIRBRUSH, kind("system-everyday-airbrush"))
        assertEquals(BrushToolKind.BRUSH, kind("system-everyday-watercolor"))
        assertEquals(BrushToolKind.ERASER, kind("system-everyday-eraser"))
        assertEquals(BrushToolKind.BLEND, kind("system-everyday-smudge"))
        assertEquals(BrushToolKind.DECORATION, kind("system-everyday-scatter"))
        assertEquals("the default brush of a button stays one of its own group", "Pencil",
            BrushToolKinds.rememberedBrush(BrushToolKind.PENCIL, emptyMap(), system, emptyMap())?.groupName)
    }

    @Test fun makingTheTreeAgainGivesTheSameTree() {
        val pagesText = BrushPages.encode(BrushPages(listOf(BrushPage("Sketch", listOf("w1")), BrushPage("My brushes", listOf("i1")))))
        for (start in listOf("", pagesText)) {
            val first = BrushTreeMigration.build(start, system, imported, registered, names, factoryGroups)
            val second = BrushTreeMigration.build(start, system, imported, registered, names, factoryGroups)
            assertEquals(first, second)
            assertEquals("and it is stored as it is", first, BrushTree.decode(BrushTree.encode(first)))
            assertSame("brushes already filed are not filed again", first, first.withUnfiled(imported))
        }
    }

    @Test fun aBrushImportedLaterGoesIntoItsLibraryOnce() {
        val tree = BrushTreeMigration.build("", system, imported, registered, names, factoryGroups)
        val later = tree.withUnfiled(imported + brush("w4", "Watercolours/Wet") + brush("n1", "New library/Set"))
        assertEquals(listOf("w1", "w2", "w4"), later.child(BrushTree.MINE, "Watercolours").children[0].brushIds)
        assertEquals(listOf("n1"), later.child(BrushTree.MINE, "New library").children.single().brushIds)
        val removed = later.removeBrushes(listOf(BrushPlace(later.locate("w4")!!, "w4")))
        assertSame("a brush taken out of every category is not filed again", removed, removed.withUnfiled(imported + brush("w4", "Watercolours/Wet")))
    }

    @Test fun subCategoriesReachAtMostFiveLevelsBelowTheTabs() {
        var tree = BrushTree().ensureTops()
        var parent = BrushTree.MINE
        for (level in 1..BrushTree.MAX_DEPTH) {
            tree = tree.addCategory(parent, "Level $level", "l$level")
            assertEquals(level, tree.depth("l$level")); parent = "l$level"
        }
        assertSame("a sixth level is refused", tree, tree.addCategory(parent, "Too deep", "l6"))
        val other = tree.addCategory(null, "Other", "other").addCategory("other", "Child", "child")
        assertSame("a subtree that would reach too deep is not moved there", other, other.move("child", "l5", 0))
        assertEquals("but fits one level up", 5, other.move("child", "l4", 0).depth("child"))
        assertSame("a category is not moved into itself", other, other.move("l1", "l3", 0))
        val (placed, flattened) = tree.place("l3", listOf(listOf("a", "b", "c", "d") to "deep"))
        assertTrue("a path deeper than allowed is cut, and says so", flattened)
        assertEquals("its brushes land at the deepest level allowed", 5, placed.depth(placed.locate("deep")!!))
    }

    @Test fun selectedBrushesAreMovedCopiedRemovedAndGatheredIntoANewCategory() {
        var tree = BrushTree().ensureTops().addCategory(null, "A", "a").addCategory(null, "B", "b")
            .addBrushes("a", listOf("x", "y", "z")).addBrushes("b", listOf("q"))
        assertEquals("new tabs come before My brushes", listOf(BrushTree.BASIC, "a", "b", BrushTree.MINE), tree.tops.map { it.id })
        val picked = listOf(BrushPlace("a", "x"), BrushPlace("a", "z"))
        val moved = tree.moveBrushes(picked, "b")
        assertEquals(listOf("y"), moved.find("a")!!.brushIds); assertEquals(listOf("q", "x", "z"), moved.find("b")!!.brushIds)
        val copied = tree.copyBrushes(picked, "b")
        assertEquals("copying leaves them where they were", listOf("x", "y", "z"), copied.find("a")!!.brushIds)
        assertEquals(listOf("q", "x", "z"), copied.find("b")!!.brushIds)
        assertEquals(listOf("y"), tree.removeBrushes(picked).find("a")!!.brushIds)
        val gathered = tree.newCategoryFrom(picked, "b", "Inks", "inks")
        assertEquals(listOf("x", "z"), gathered.find("inks")!!.brushIds)
        assertEquals("the new category sits where the user picked", "b", gathered.parentId("inks"))
        assertEquals("and is shown", "inks", gathered.open)
        tree = gathered
        assertEquals("tabs reorder between Basic and My brushes", listOf(BrushTree.BASIC, "b", "a", BrushTree.MINE), tree.move("a", null, 99).tops.map { it.id })
        assertSame("Basic is not deleted", tree, tree.delete(BrushTree.BASIC))
        val deleted = tree.delete("b")
        assertNull(deleted.find("inks"))
        assertTrue("its brushes stay reachable, in My brushes", deleted.find(BrushTree.MINE)!!.brushIds.containsAll(listOf("q", "x", "z")))
        assertEquals("renamed", "Pens", tree.rename("a", "  Pens ").find("a")!!.name)
    }

    @Test fun deletingACategoryWithItsBrushesSparesSharedAndFactoryBrushes() {
        val factory = system.first().id
        val edited = brush(BrushInPlaceEdit.recordId(factory)).copy(derivedFromFactoryId = factory)
        val stored = listOf(brush("x"), brush("y"), brush("shared"), brush("other"), edited)
        val tree = BrushTree().ensureTops().addCategory(null, "Inks", "inks").addCategory("inks", "Fine", "fine").addCategory(null, "Keep", "keep")
            .addBrushes("inks", listOf("x", "shared", factory)).addBrushes("fine", listOf("y", "x")).addBrushes("keep", listOf("shared", "other"))
        assertEquals("its own brushes and its sub-categories', each once", setOf("x", "y"), deletableWith(tree, "inks", stored))
        assertEquals("a brush also in its parent stays there", setOf("y"), deletableWith(tree, "fine", stored))
        assertEquals(emptySet<String>(), deletableWith(tree, "gone", stored))
        val deleted = tree.delete("inks") { it !in setOf("x", "y") }
        assertNull(deleted.find("inks")); assertNull(deleted.find("fine"))
        assertEquals("the deleted brushes are filed nowhere, the rest are still reachable", setOf("shared", "other", factory), deleted.allBrushIds())
        assertSame("and are not filed again", deleted, deleted.withUnfiled(stored.filter { it.id !in setOf("x", "y") }))
    }

    @Test fun aCategoryTravelsAsAPackAndComesBackAsItWas() {
        val tree = BrushTree().ensureTops().addCategory(null, "Inks", "inks").addBrushes("inks", listOf("i1"))
            .addCategory("inks", "Fine", "fine").addBrushes("fine", listOf("i2", "i3")).addCategory("fine", "Empty", "empty")
        val library = listOf("i1", "i2", "i3").associateWith { brush(it) }
        val work = Files.createTempDirectory("inkloom-pack").toFile()
        try {
            val file = File(work, "inks.${BrushPackCodec.EXTENSION}")
            val written = file.outputStream().use { out ->
                BrushPackCodec.write(tree.packOf("inks")!!, library, { brush, output -> output.write("brush:${brush.id}".toByteArray()) }, out)
            }
            assertEquals(3, written.brushes)
            val read = BrushPackCodec.read(file, File(work, "extracted"))
            assertEquals("Inks", read.name)
            assertEquals("each brush file comes back", listOf("brush:i1"), read.brushes.map { File(it).readText() })
            // As the importer does: each file becomes a brush with a new id, then the tree is made under the open category.
            fun ids(node: BrushPackNode): BrushPackNode = node.copy(brushes = node.brushes.map { "new-" + File(it).readText().removePrefix("brush:") }, children = node.children.map(::ids))
            val target = BrushTree().ensureTops().addCategory(BrushTree.MINE, "Shared", "shared")
            val (placed, flattened) = target.placePack("shared", ids(read))
            assertFalse(flattened)
            val inks = placed.find("shared")!!.children.single()
            assertEquals("Inks", inks.name); assertEquals(listOf("new-i1"), inks.brushIds)
            assertEquals(listOf("new-i2", "new-i3"), inks.children.single().brushIds)
            assertEquals("an empty sub-category comes too", "Empty", inks.children.single().children.single().name)
        } finally { work.deleteRecursively() }
    }

    @Test fun theTreeIsInTheSettingsBackup() {
        val tree = BrushTreeMigration.build("", system, imported, registered, names, factoryGroups).setCollapsed(BrushTree.MINE, true)
        val saved = AppSettingsBackupCodec.encode(AppSettings(brushTree = BrushTree.encode(tree)), emptyList())
        val restored = AppSettingsBackupCodec.decode(saved).getOrThrow().settings
        assertEquals(tree, BrushTree.decode(restored.brushTree))
    }

    // ---- Folder imports land where the user is ----

    /** A folder import: the brushes' groups start with the folder's own name, which the open category stands for. */
    private fun folderImport(tree: BrushTree, root: String, groups: List<String>, brushes: List<Pair<String, String>>) =
        tree.place(tree.openCategory!!.id, brushes.map { (group, id) -> BrushTree.groupSegments(group).drop(1) to id },
            groups.map { BrushTree.groupSegments(it).drop(1) }.filter { it.isNotEmpty() })

    private val folder = listOf("Kit", "Kit/Pens", "Kit/Pens/Fine", "Kit/Paint") to
        listOf("Kit" to "k0", "Kit/Pens" to "k1", "Kit/Pens/Fine" to "k2", "Kit/Paint" to "k3")

    @Test fun aFolderImportsIntoTheOpenTab() {
        val tree = BrushTree().ensureTops().addCategory(null, "Mine too", "tab").select("tab")
        val (placed, flattened) = folderImport(tree, "Kit", folder.first, folder.second)
        assertFalse(flattened)
        assertEquals("the folder's own brushes in the open category", listOf("k0"), placed.find("tab")!!.brushIds)
        assertEquals("its sub-folders as sub-categories, in order", listOf("Pens", "Paint"), placed.names("tab"))
        assertEquals(listOf("k2"), placed.child(placed.child("tab", "Pens").id, "Fine").brushIds)
    }

    @Test fun aFolderImportsIntoANestedSubCategoryAndIntoANewOne() {
        val nested = BrushTree().ensureTops().addCategory(BrushTree.MINE, "Sets", "sets").addCategory("sets", "2024", "y").select("y")
        val (placed, _) = folderImport(nested, "Kit", folder.first, folder.second)
        assertEquals(listOf("k0"), placed.find("y")!!.brushIds)
        assertEquals(listOf("Pens", "Paint"), placed.names("y"))
        // A category the user just made and is on.
        val fresh = BrushTree().ensureTops().addCategory(null, "New", "new").select("new")
        assertEquals("new", fresh.openCategory!!.id)
        assertEquals(listOf("k3"), folderImport(fresh, "Kit", folder.first, folder.second).first.child("new", "Paint").brushIds)
        // No category open: My brushes is the place.
        val none = BrushTree().ensureTops().copy(open = BrushTree.MINE)
        assertEquals(listOf("k0"), folderImport(none, "Kit", folder.first, folder.second).first.find(BrushTree.MINE)!!.brushIds)
    }

    @Test fun aDeepFolderIsCutAtTheLimitAndSaysSo() {
        val tree = BrushTree().ensureTops().addCategory(BrushTree.MINE, "Sets", "sets").select("sets")
        val deep = (1..7).runningFold("Kit") { path, level -> "$path/L$level" }
        val (placed, flattened) = folderImport(tree, "Kit", deep, deep.mapIndexed { index, path -> path to "d$index" })
        assertTrue(flattened)
        val deepest = placed.locate("d7")!!
        assertEquals("the deepest brushes land at the fifth level", BrushTree.MAX_DEPTH, placed.depth(deepest))
        assertEquals("together with those of the last level allowed", deepest, placed.locate("d4"))
        assertEquals("the levels above keep their own", 4, placed.depth(placed.locate("d3")!!))
    }

    @Test fun choosingABrushShowsItsCategory() {
        val tree = BrushTreeMigration.build("", system, imported, registered, names, factoryGroups)
        val wet = tree.child(tree.child(BrushTree.MINE, "Watercolours").id, "Wet").id
        val folded = tree.setCollapsed(tree.child(BrushTree.MINE, "Watercolours").id, true)
        val shown = folded.select(folded.locate("w2")!!)
        assertEquals(wet, shown.open)
        assertEquals(BrushTree.MINE, shown.openTop!!.id)
        assertFalse("the categories above it unfold", shown.child(BrushTree.MINE, "Watercolours").collapsed)
        assertEquals(BrushPlace(wet, "w2").categoryId, shown.locate("w2"))
    }

    @Test fun aTreeWithoutTheFactoryBrushesRepairsItself() {
        val shown = system.mapTo(mutableSetOf()) { it.id }
        val built = BrushTreeMigration.build("", system, imported, registered, names, factoryGroups)
        assertSame("a tree with factory brushes is left alone", built, BrushTreeMigration.repair(built, names, shown))
        // Every factory brush gone: the kinds come back with their brushes, the user's own stay.
        val emptied = built.removeBrushes(built.all().flatMap { c -> c.brushIds.filter { it in shown }.map { BrushPlace(c.id, it) } }.toList())
        assertTrue(emptied.allBrushIds().none { it in shown })
        val repaired = BrushTreeMigration.repair(emptied, names, shown)
        BrushTreeMigration.KINDS.forEach { (kind, ids) ->
            assertEquals(kind, ids, repaired.find(BrushTreeMigration.kindId(kind))!!.brushIds)
        }
        assertTrue("the user's brushes stay", repaired.allBrushIds().containsAll(emptied.allBrushIds()))
        // A tree that lost Basic's kinds altogether gets them too.
        val bare = BrushTree(listOf(BrushCategory(BrushTree.BASIC, "基本"), BrushCategory(BrushTree.MINE, "我的笔刷", listOf("loose"))))
        assertEquals(kinds, BrushTreeMigration.repair(bare, names, shown).names(BrushTree.BASIC))
    }

    @Test fun anUpdateWithNoPageShownOpensOnBasicsFirstKind() {
        assertEquals(BrushTreeMigration.kindId("pencil"), BrushTreeMigration.build("", system, emptyList(), emptyList(), names, factoryGroups).open)
        assertEquals("a library of the user's own opens on My brushes", BrushTree.MINE,
            BrushTreeMigration.build("", system, imported, registered, names, factoryGroups).open)
    }

    @Test fun basicShowsItsBrushesBeforeTheAddTile() {
        val tree = BrushTreeMigration.build("", system, emptyList(), emptyList(), names, factoryGroups)
        val library = system.associateBy { it.id }
        // Basic holds no brushes of its own: the add tile goes after its kinds, so a short panel opens on brushes.
        assertTrue(app.inkloom.ui.addTileAfterSubCategories(tree, tree.find(BrushTree.BASIC)!!, library))
        // A kind with its brushes keeps the tile right after them.
        assertFalse(app.inkloom.ui.addTileAfterSubCategories(tree, tree.find(BrushTreeMigration.kindId("pencil"))!!, library))
        assertFalse("a category with neither", app.inkloom.ui.addTileAfterSubCategories(tree, tree.find(BrushTree.MINE)!!, library))
    }

    @Test fun aPackSavedWithZipAddedToItsNameStillImportsAsAPack() {
        val tree = BrushTree().ensureTops().addCategory(null, "Inks", "inks").addBrushes("inks", listOf("i1"))
        val work = Files.createTempDirectory("inkloom-pack-name").toFile()
        try {
            val pack = File(work, "inks.zip")
            pack.outputStream().use { out -> BrushPackCodec.write(tree.packOf("inks")!!, mapOf("i1" to brush("i1")), { b, o -> o.write(b.id.toByteArray()) }, out) }
            assertTrue(BrushPackCodec.isPack("Inks.${BrushPackCodec.EXTENSION}") { null })
            assertTrue("a picker added .zip", BrushPackCodec.isPack("铅笔.${BrushPackCodec.EXTENSION}.zip") { null })
            assertTrue("any other name: the contents list says so", BrushPackCodec.isPack("download.zip") { pack.inputStream() })
            // A zip of something else, and a brush file, are not packs.
            val other = File(work, "brushes.zip").apply { java.util.zip.ZipOutputStream(outputStream()).use { z ->
                z.putNextEntry(java.util.zip.ZipEntry("a.inkbrush")); z.write(1); z.closeEntry() } }
            assertFalse(BrushPackCodec.isPack("brushes.zip") { other.inputStream() })
            assertFalse(BrushPackCodec.isPack("pencil.inkbrush") { pack.inputStream() })
            assertFalse("an unreadable file is not a pack", BrushPackCodec.isPack("broken.zip") { error("gone") })
        } finally { work.deleteRecursively() }
    }
}
