package app.inkloom

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import app.inkloom.document.Material
import app.inkloom.document.MaterialKind
import app.inkloom.document.MaterialLibrary
import app.inkloom.document.MaterialShelf
import app.inkloom.ui.MaterialFolderActions
import app.inkloom.ui.MaterialImportKind
import app.inkloom.ui.MaterialItemActions
import app.inkloom.ui.MaterialLibraryActions
import app.inkloom.ui.MaterialLibraryPane
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Gap 19: the material library's folders, tags, search, details and drag out of the grid. */
class MaterialLibraryPaneTest {
    @get:Rule val compose = createComposeRule()

    private fun image(name: String, folder: String, tags: List<String>, at: Long) = Material(name = name, kind = MaterialKind.IMAGE,
        imageAssetPath = "/missing/$name.png", imageWidth = 4, imageHeight = 4, folder = folder, tags = tags, createdAt = at)

    private val sword = image("Sword", "Props/Weapons", listOf("metal"), 3)
    private val shield = image("Shield", "Props", listOf("metal", "round"), 2)
    private val pine = image("Pine", "Nature", listOf("green"), 1)

    private var shelf by mutableStateOf(MaterialShelf(listOf(sword, shield, pine), listOf("Empty")))
    private val placed = mutableListOf<String>()
    private val dropped = mutableListOf<Pair<String, Offset>>()
    private val imports = mutableListOf<Pair<MaterialImportKind, String>>()

    private val actions = MaterialLibraryActions(
        item = MaterialItemActions(onPlace = { placed += it.name }, onUpdate = { updated ->
            shelf = shelf.copy(materials = shelf.materials.map { if (it.id == updated.id) MaterialLibrary.normalized(updated) else it })
        }, onExport = {}, onDelete = { gone -> shelf = shelf.copy(materials = shelf.materials.filterNot { it.id == gone.id }) }),
        folders = MaterialFolderActions(
            onAdd = { parent, name -> shelf = MaterialLibrary.addFolder(shelf, parent, name) },
            onMove = { from, to -> shelf = MaterialLibrary.moveFolder(shelf, from, to) },
            onDelete = { shelf = MaterialLibrary.deleteFolder(shelf, it) }),
        onImport = { kind, folder -> imports += kind to folder }, onExportAll = { _, _ -> },
        onDrop = { material, at -> dropped += material.name to at },
    )

    private fun show() = compose.setContent {
        MaterialLibraryPane(shelf, { en, _ -> en }, actions, Modifier.width(520.dp), bodyModifier = Modifier.fillMaxWidth().height(360.dp))
    }

    @Test fun foldersTagsAndSearchNarrowTheGrid() {
        show()
        compose.onNodeWithContentDescription("Pine").assertIsDisplayed()
        compose.onNodeWithText("Props").performClick()
        compose.onNodeWithContentDescription("Sword").assertIsDisplayed()
        compose.onNodeWithContentDescription("Shield").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pine").assertDoesNotExist()
        compose.onNodeWithText("#round").performClick()
        compose.onNodeWithContentDescription("Sword").assertDoesNotExist()
        compose.onNodeWithText("All").performClick()
        compose.onNodeWithContentDescription("Search").performTextReplacement("pin")
        compose.onNodeWithContentDescription("Pine").assertIsDisplayed()
        compose.onNodeWithContentDescription("Shield").assertDoesNotExist()
        compose.onNodeWithContentDescription("Search").performTextReplacement("zzz")
        compose.onNodeWithText("Nothing found").assertIsDisplayed()
    }

    @Test fun theSelectedMaterialIsRenamedTaggedPlacedAndDeleted() {
        show()
        compose.onNodeWithContentDescription("Pine").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithContentDescription("Tags").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithContentDescription("Tags").performTextReplacement("green, tree")
        compose.waitUntil(5_000) { shelf.materials.first { it.id == pine.id }.tags == listOf("green", "tree") }
        compose.onNodeWithContentDescription("Name").performTextReplacement("Pine tree")
        compose.waitUntil(5_000) { shelf.materials.first { it.id == pine.id }.name == "Pine tree" }
        compose.onNodeWithText("Place").performClick()
        assertEquals(listOf("Pine tree"), placed)
        compose.onNodeWithContentDescription("Delete").performClick()
        compose.waitForIdle()
        assertTrue(shelf.materials.none { it.id == pine.id })
    }

    @Test fun aNewFolderNestsInTheSelectedOneAndImportsGoThere() {
        show()
        compose.onNodeWithText("Props").performClick()
        compose.onNodeWithContentDescription("New folder").performClick()
        compose.onNodeWithContentDescription("Folder name").performTextReplacement("Armour")
        compose.onNodeWithContentDescription("OK").performClick()
        compose.waitUntil(5_000) { "Props/Armour" in MaterialLibrary.tree(shelf) }
        compose.onNodeWithText("Armour").performClick()
        compose.onNodeWithContentDescription("Import").performClick()
        compose.onNodeWithText("Brush tips").performClick()
        assertEquals(listOf(MaterialImportKind.BRUSH_TIPS to "Props/Armour"), imports)
    }

    @Test fun aLongPressDragsTheMaterialOut() {
        show()
        compose.onNodeWithContentDescription("Shield").performTouchInput {
            down(center)
            advanceEventTime(1_000)
            moveBy(Offset(120f, 40f)); moveBy(Offset(120f, 40f))
            up()
        }
        compose.waitForIdle()
        assertTrue(dropped.any { it.first == "Shield" })
    }
}
