package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Test

class MaterialPaletteTest {
    private fun image(name: String, createdAt: Long, uses: Int = 0, favorite: Boolean = false, folder: String = "") =
        Material(name = name, kind = MaterialKind.IMAGE, imageAssetPath = "/a/$name.png", imageWidth = 200, imageHeight = 100,
            createdAt = createdAt, uses = uses, favorite = favorite, folder = folder)

    private val materials = listOf(image("beta", 2, uses = 5, folder = "b"), image("Alpha", 3, uses = 1, favorite = true, folder = "c"),
        image("gamma", 1, uses = 9, folder = "a"))

    @Test fun `materials sort by name, date added, frequency or folder, either way`() {
        fun names(sort: MaterialSort, descending: Boolean) = MaterialLibrary.filter(materials, MaterialFilter(), sort, descending).map { it.name }
        assertEquals(listOf("Alpha", "beta", "gamma"), names(MaterialSort.NAME, false))
        assertEquals(listOf("Alpha", "beta", "gamma"), names(MaterialSort.DATE, true))
        assertEquals(listOf("gamma", "beta", "Alpha"), names(MaterialSort.FREQUENCY, true))
        assertEquals(listOf("gamma", "beta", "Alpha"), names(MaterialSort.FOLDER, false))
    }

    @Test fun `the Favorite folder shows only materials with the heart`() {
        assertEquals(listOf("Alpha"), MaterialLibrary.filter(materials, MaterialFilter(favorites = true)).map { it.name })
    }

    @Test fun `scale up or down decides the pasted size`() {
        val picture = image("p", 0)
        assertEquals(.5f, MaterialPlacement.pasteScale(picture, 200f, 1000f), 1e-4f)
        // Expand in full covers the whole area; Fit to scale fits inside it.
        assertEquals(10f, MaterialPlacement.pasteScale(picture.copy(paste = MaterialPaste.EXPAND_IN_FULL), 400f, 1000f), 1e-4f)
        assertEquals(2f, MaterialPlacement.pasteScale(picture.copy(paste = MaterialPaste.FIT_TO_SCALE), 400f, 1000f), 1e-4f)
    }

    @Test fun `a palette material needs its file`() {
        val result = runCatching { Material(name = "Set", kind = MaterialKind.COLOR_SET) }
        assertEquals(true, result.isFailure)
        assertEquals(true, Material(name = "Set", kind = MaterialKind.COLOR_SET, payloadPath = "/x.cls").kind.isPayload)
    }
}
