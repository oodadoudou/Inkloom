package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class MaterialLibraryTest {
    @Test fun cspCategoryFoldersComeFirstBesideTheUsersFoldersAndAreAddedOnce() {
        val seeded = MaterialCategories.seeded(listOf("Mine", "Pose"))
        assertEquals(1, seeded.count { it == "Pose" })
        assertTrue(seeded.containsAll(listOf("Mine", "Monochromatic pattern", "3D")))
        val tree = MaterialLibrary.tree(MaterialShelf(emptyList(), seeded + "Mine/Inks"))
        assertEquals(MaterialCategory.entries.map { it.path } + listOf("Mine", "Mine/Inks"), tree)
    }

    private fun image(name: String, folder: String = "", tags: List<String> = emptyList(), at: Long = 0) =
        Material(name = name, kind = MaterialKind.IMAGE, imageAssetPath = "/tmp/$name.png", imageWidth = 4, imageHeight = 4,
            folder = folder, tags = tags, createdAt = at)

    @Test fun folderPathsAreCleanedAndLimited() {
        assertEquals("Characters/Hair", MaterialLibrary.folderPath(" Characters // Hair/ "))
        assertEquals("a/b", MaterialLibrary.folderPath("a\\..\\b"))
        assertEquals("", MaterialLibrary.folderPath(" / "))
        assertEquals(MaterialLibrary.MAX_DEPTH, MaterialLibrary.depth(MaterialLibrary.folderPath("1/2/3/4/5/6/7/8")))
        assertEquals("Characters", MaterialLibrary.parent("Characters/Hair"))
        assertEquals("Hair", MaterialLibrary.name("Characters/Hair"))
    }

    @Test fun tagsAreTrimmedAndKeptOnceRegardlessOfCase() {
        assertEquals(listOf("tree", "Night sky"), MaterialLibrary.parseTags("#tree, Tree，Night sky,,  "))
        assertEquals(MaterialLibrary.MAX_TAGS, MaterialLibrary.tags(List(30) { "t$it" }).size)
    }

    @Test fun theTreeListsAncestorsAndEmptyFoldersInOrder() {
        val shelf = MaterialShelf(listOf(image("a", "Props/Weapons"), image("b", "characters")), folders = listOf("Backgrounds", "Props"))
        assertEquals(listOf("Backgrounds", "characters", "Props", "Props/Weapons"), MaterialLibrary.tree(shelf))
    }

    @Test fun filterByFolderTagAndSearch() {
        val sword = image("Sword", "Props/Weapons", listOf("metal"), at = 3)
        val shield = image("Shield", "Props", listOf("Metal", "round"), at = 2)
        val tree = image("Pine tree", "Nature", listOf("green"), at = 1)
        val all = listOf(tree, shield, sword)
        assertEquals(listOf(sword, shield), MaterialLibrary.filter(all, MaterialFilter(folder = "Props")))
        assertEquals(listOf(sword), MaterialLibrary.filter(all, MaterialFilter(folder = "Props/Weapons")))
        assertEquals(listOf(sword, shield), MaterialLibrary.filter(all, MaterialFilter(tag = "METAL")))
        assertEquals(listOf(tree), MaterialLibrary.filter(all, MaterialFilter(query = "pine")))
        assertEquals(listOf(tree), MaterialLibrary.filter(all, MaterialFilter(query = "nature")))
        assertEquals(listOf(shield), MaterialLibrary.filter(all, MaterialFilter(query = "#round")))
        assertEquals(emptyList<Material>(), MaterialLibrary.filter(all, MaterialFilter(query = "#roun")))
        assertEquals(listOf(shield), MaterialLibrary.filter(all, MaterialFilter(query = "metal sh")))
        assertEquals(listOf("Metal", "green", "round"), MaterialLibrary.tagsOf(all))
    }

    @Test fun movingAFolderTakesItsSubfoldersAndMaterials() {
        val shelf = MaterialShelf(listOf(image("a", "Props/Weapons"), image("b", "Props"), image("c", "Other")), listOf("Props/Empty"))
        val moved = MaterialLibrary.moveFolder(shelf, "Props", "Archive/Props")
        assertEquals(listOf("Archive/Props/Weapons", "Archive/Props", "Other"), moved.materials.map { it.folder })
        assertEquals(listOf("Archive/Props/Empty"), moved.folders)
        assertTrue(runCatching { MaterialLibrary.moveFolder(shelf, "Props", "Props/Weapons/Deeper") }.isFailure)
        assertEquals(shelf, MaterialLibrary.moveFolder(shelf, "Props", "Props"))
    }

    @Test fun deletingAFolderLiftsItsContentsIntoTheParent() {
        val shelf = MaterialShelf(listOf(image("a", "Props/Weapons/Swords"), image("b", "Props/Weapons")), listOf("Props/Weapons/Empty"))
        val lifted = MaterialLibrary.deleteFolder(shelf, "Props/Weapons")
        assertEquals(listOf("Props/Swords", "Props"), lifted.materials.map { it.folder })
        assertEquals(listOf("Props/Empty"), lifted.folders)
    }

    @Test fun addingAFolderNestsIt() {
        val shelf = MaterialLibrary.addFolder(MaterialShelf(emptyList(), emptyList()), "Props", "Weapons/Guns")
        assertEquals(listOf("Props/Weapons Guns"), shelf.folders)
        assertEquals(shelf, MaterialLibrary.addFolder(shelf, "Props", "Weapons Guns"))
    }

    @Test fun theStoreKeepsFoldersTagsAndOldMaterials() {
        val root = Files.createTempDirectory("material-library").toFile()
        try {
            // A materials.json written before folders and tags existed.
            java.io.File(root, "materials.json").writeText("""[{"id":"old","name":"Old","kind":"IMAGE","imageAssetPath":"/tmp/o.png","imageWidth":2,"imageHeight":2}]""")
            val store = MaterialStore(root)
            val old = store.list().single()
            assertEquals("", old.folder); assertEquals(emptyList<String>(), old.tags)
            store.update(old.copy(name = "  ", folder = " Props / ", tags = listOf("a", "A", " b ")))
            val updated = MaterialStore(root).list().single()
            assertEquals("Old", updated.name); assertEquals("Props", updated.folder); assertEquals(listOf("a", "b"), updated.tags)
            assertEquals(listOf("Props/Empty"), store.saveFolders(listOf(" Props/Empty ", "", "Props/Empty")))
            assertEquals(listOf("Props/Empty"), MaterialStore(root).folders())
        } finally { root.deleteRecursively() }
    }

    @Test fun newKindsNeedTheirContent() {
        assertTrue(runCatching { Material(name = "x", kind = MaterialKind.BALLOON) }.isFailure)
        assertTrue(runCatching { Material(name = "x", kind = MaterialKind.TONE) }.isFailure)
        assertTrue(runCatching { Material(name = "x", kind = MaterialKind.BRUSH_TIP) }.isFailure)
        Material(name = "x", kind = MaterialKind.TONE, generator = LayerGenerator.Tone())
        Material(name = "x", kind = MaterialKind.BRUSH_TIP, imageAssetPath = "/tmp/tip.png")
    }

    @Test fun garbageCollectionSeesThumbnailsAndObjectImages() {
        val picture = PageElement.Image(x = 0f, y = 0f, width = 10f, height = 10f, assetPath = "/tmp/sticker.png")
        val text = PageElement.Text(x = 0f, y = 0f, text = "Hi")
        val document = MaterialStore.asDocument(listOf(
            Material(name = "Hi", kind = MaterialKind.TEXT, elements = listOf(text, picture), thumbnailAssetPath = "/tmp/thumb.png")))
        val paths = document.pages.flatMap { it.elements }.filterIsInstance<PageElement.Image>().map { it.assetPath }.toSet()
        assertEquals(setOf("/tmp/sticker.png", "/tmp/thumb.png"), paths)
    }
}
