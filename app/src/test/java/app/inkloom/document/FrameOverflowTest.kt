package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Layers breaking out of their frames, frame templates, and old files without the new fields. */
class FrameOverflowTest {
    private val border = FrameBorder(listOf(FrameGeometry.rectangle(.1f, .1f, .9f, .9f)), lineWidth = 8f)
    private val folder = InkLayer(id = "frame", name = "Frame", role = LayerRole.FOLDER, frame = border)
    private val inside = InkLayer(id = "inside", name = "Inside", parentId = folder.id)
    private val outside = InkLayer(id = "outside", name = "Outside", parentId = folder.id, outsideFrame = true)
    private val line = InkLayer(id = "line", name = "Border", parentId = folder.id, frameBorderOf = folder.id, outsideFrame = true, locked = true)
    private val top = InkLayer(id = "top", name = "Top")

    @Test fun layersShownOutsideTheFrameLeaveTheMaskAndSitAboveTheFolder() {
        val roots = LayerCompositingTree.roots(listOf(folder, inside, outside, line, top))
        assertEquals(listOf("frame", "outside", "top"), roots.map { it.layer.id })
        assertEquals("the border line never leaves", listOf("inside", "line"), roots.first().children.map { it.layer.id })
    }

    @Test fun anOrdinaryFolderKeepsEveryChild() {
        val plain = folder.copy(frame = null)
        assertEquals(listOf("inside", "outside"), LayerCompositingTree.roots(listOf(plain, inside, outside)).single().children.map { it.layer.id })
    }

    @Test fun aHiddenFrameFolderHidesItsBreakOutLayers() {
        val roots = LayerCompositingTree.roots(listOf(folder.copy(visible = false), inside, outside))
        assertFalse(roots.first { it.layer.id == "outside" }.layer.visible)
    }

    @Test fun frameTemplatesScaleToThePageAndTakeNewIds() {
        val material = FrameTemplates.register("Four", folder, pageWidth = 1000f)
        assertEquals(MaterialKind.FRAMES, material.kind)
        var n = 0
        val placed = FrameTemplates.placed(material, pageWidth = 2000f) { "id-${n++}" }
        assertEquals(16f, placed.lineWidth, 1e-4f)
        assertEquals(listOf("id-0"), placed.frames.map { it.id })
        assertEquals(border.frames.single().points, placed.frames.single().points)
        assertTrue(runCatching { Material(name = "x", kind = MaterialKind.FRAMES) }.isFailure)
        assertTrue(runCatching { Material(name = "x", kind = MaterialKind.TEMPLATE, page = InkPage(), frames = border) }.isFailure)
    }

    @Test fun frameMaterialsSurviveTheStore() {
        val directory = java.io.File.createTempFile("frames", "").also { it.delete(); it.mkdirs() }
        try {
            val store = MaterialStore(directory)
            val material = FrameTemplates.register("Four", folder, 1000f)
            store.add(material)
            assertEquals(material, store.list().single())
        } finally { directory.deleteRecursively() }
    }

    @Test fun oldFilesLoadWithoutTheNewFields() {
        val json = Json { ignoreUnknownKeys = true }
        val page = json.decodeFromString(InkPage.serializer(), """{"id":"p","title":"Old","layers":[{"id":"l","name":"Layer"}]}""")
        assertFalse(page.spread)
        assertFalse(page.layers.single().outsideFrame)
        val material = json.decodeFromString(Material.serializer(), """{"id":"m","name":"Page","kind":"TEMPLATE","page":{"id":"p"}}""")
        assertEquals(null, material.frames)
        assertNotEquals(MaterialKind.FRAMES, material.kind)
    }
}
