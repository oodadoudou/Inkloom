package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MaterialPaletteTest {
    @get:Rule val temporary = TemporaryFolder()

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

    @Test fun `a colour set material keeps its contents through a material package`() {
        val source = temporary.newFolder("source")
        val file = java.io.File(source, "set.cls").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        val material = Material(name = "Skin", kind = MaterialKind.COLOR_SET, payloadPath = file.path)
        val zip = java.io.ByteArrayOutputStream().also { MaterialPackage(source).export(listOf(material), it) }.toByteArray()
        val target = temporary.newFolder("target")
        val imported = MaterialPackage(target).import(zip.inputStream()).materials.single()
        assertEquals(MaterialKind.COLOR_SET, imported.kind)
        val copy = java.io.File(requireNotNull(imported.payloadPath))
        assertEquals(true, copy.path.startsWith(target.path))
        assertEquals(listOf<Byte>(1, 2, 3, 4), copy.readBytes().toList())
    }

    @Test fun `adjust according to destination fits the frame under the drop, fit to text takes the text's height`() {
        val frame = FrameGeometry.rectangle(.1f, .1f, .5f, .3f)
        val page = InkPage(width = 1000f, height = 1000f, layers = listOf(InkLayer(id = "f", name = "Frame", frame = FrameBorder(listOf(frame)))),
            elements = listOf(PageElement.Text(x = .6f, y = .6f, width = 200f, height = 40f, text = "Hi")))
        val picture = image("p", 0).copy(paste = MaterialPaste.ADJUST_TO_DESTINATION)
        val (_, area) = MaterialPlacement.pasteArea(page, picture, PagePoint(.2f, .2f))
        assertEquals(listOf(300f, 200f, 400f, 200f), area.toList().map { Math.round(it).toFloat() })
        assertEquals(2f, MaterialPlacement.pasteScale(picture, area[2], area[3]), 1e-3f)
        val toText = picture.copy(paste = MaterialPaste.FIT_TO_TEXT)
        val (_, textArea) = MaterialPlacement.pasteArea(page, toText, PagePoint(.65f, .62f))
        assertEquals(.4f, MaterialPlacement.pasteScale(toText, textArea[2], textArea[3]), 1e-3f)
        // Nowhere to fit: pasted as Adjust after pasting.
        assertEquals(MaterialPaste.ADJUST_AFTER_PASTING, MaterialPlacement.pasteArea(page, toText, PagePoint(.9f, .1f)).first.paste)
    }

    @Test fun `on a cropped page a picture fits the frame and text under the drop`() {
        val frame = FrameGeometry.rectangle(.6f, .1f, .9f, .3f)
        val page = InkPage(width = 1000f, height = 1000f, crop = PageCrop(left = .5f, top = 0f, right = 1f, bottom = 1f),
            layers = listOf(InkLayer(id = "f", name = "Frame", frame = FrameBorder(listOf(frame)))),
            elements = listOf(PageElement.Text(x = .6f, y = .6f, width = 200f, height = 40f, text = "Hi")))
        val picture = image("p", 0).copy(paste = MaterialPaste.ADJUST_TO_DESTINATION)
        // x = .5 on the visible half is x = .75 on the page, inside the frame.
        val (sized, area) = MaterialPlacement.pasteArea(page, picture, PagePoint(.5f, .2f))
        assertEquals(MaterialPaste.ADJUST_TO_DESTINATION, sized.paste)
        assertEquals(listOf(250f, 200f, 300f, 200f), area.toList().map { Math.round(it).toFloat() })
        val toText = picture.copy(paste = MaterialPaste.FIT_TO_TEXT)
        val (onText, textArea) = MaterialPlacement.pasteArea(page, toText, PagePoint(.3f, .62f))
        assertEquals(MaterialPaste.FIT_TO_TEXT, onText.paste)
        assertEquals(listOf(200f, 620f, 200f, 40f), textArea.toList().map { Math.round(it).toFloat() })
    }
}
