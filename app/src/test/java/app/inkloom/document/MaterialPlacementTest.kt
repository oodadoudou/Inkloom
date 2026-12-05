package app.inkloom.document

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialPlacementTest {
    private val page = InkPage(width = 1000f, height = 2000f)

    @Test fun objectsOnALayerBecomeABalloonOrTextMaterial() {
        val text = PageElement.Text(id = "t", x = .1f, y = .1f, width = 100f, height = 50f, text = "Hey", layerId = "L")
        val balloon = PageElement.Balloon(id = "b", x = .1f, y = .1f, width = 200f, height = 100f, layerId = "L", textId = "t")
        val other = PageElement.Text(x = .5f, y = .5f, text = "Elsewhere", layerId = "M")
        val withBalloon = MaterialPlacement.registerObjects(page.copy(elements = listOf(balloon, text, other)), "L", "Shout")
        assertEquals(MaterialKind.BALLOON, withBalloon.kind)
        assertEquals(listOf("b", "t"), withBalloon.elements.map { it.id })
        assertEquals(MaterialKind.TEXT, MaterialPlacement.registerObjects(page.copy(elements = listOf(text)), "L", "Words").kind)
        assertTrue(runCatching { MaterialPlacement.registerObjects(page, "L", "Nothing") }.isFailure)
    }

    @Test fun placedObjectsAreCentredOnTheDropPointWithNewLinkedIds() {
        val text = PageElement.Text(id = "t", x = .1f, y = .1f, width = 100f, height = 50f, text = "Hey", textSize = 40f, layerId = "L")
        val balloon = PageElement.Balloon(id = "b", x = .1f, y = .1f, width = 200f, height = 100f, layerId = "L", textId = "t")
        val material = Material(name = "Shout", kind = MaterialKind.BALLOON, elements = listOf(balloon, text),
            elementsPageWidth = 500f, elementsPageHeight = 1000f)
        var n = 0
        val placed = MaterialPlacement.objects(page, material, PagePoint(.5f, .25f)) { "id${n++}" }
        val layer = placed.layers.last()
        assertEquals("Shout", layer.name)
        val copies = placed.elements
        assertTrue(copies.all { it.layerId == layer.id && it.id != "b" && it.id != "t" })
        val newBalloon = copies.filterIsInstance<PageElement.Balloon>().single()
        val newText = copies.filterIsInstance<PageElement.Text>().single()
        assertEquals(newText.id, newBalloon.textId)
        // The page is twice as wide as the source: sizes double and the bounds centre on the point.
        assertEquals(400f, newBalloon.width, .01f)
        assertEquals(80f, newText.textSize, .01f)
        assertEquals(500f, newBalloon.x * 1000f + newBalloon.width / 2f, .5f)
        assertEquals(500f, newBalloon.y * 2000f + newBalloon.height / 2f, .5f)
    }

    @Test fun imagesLandOnTheDropPointOfACroppedPage() {
        val cropped = page.copy(crop = PageCrop(left = .5f, top = 0f, right = 1f, bottom = 1f))
        val material = Material(name = "Tree", kind = MaterialKind.IMAGE, imageAssetPath = "/tmp/tree.png", imageWidth = 100, imageHeight = 50)
        val placed = MaterialPlacement.image(cropped, material, PagePoint(.5f, .5f))
        val image = placed.elements.filterIsInstance<PageElement.Image>().single()
        assertEquals(placed.layers.last().id, image.layerId)
        // The visible half is 500 wide; its centre is x = 750 on the full page.
        assertEquals(750f, image.x * 1000f + image.width / 2f, .5f)
        assertEquals(1000f, image.y * 2000f + image.height / 2f, .5f)
        assertEquals(100f, image.width, .01f)
    }

    @Test fun aMaterialGoesOnANewLayerAboveTheEditingLayer() {
        val layers = listOf(InkLayer(id = "a", name = "A"), InkLayer(id = "f", name = "F", role = LayerRole.FOLDER),
            InkLayer(id = "c", name = "C", parentId = "f"), InkLayer(id = "top", name = "Top"))
        val start = page.copy(layers = layers)
        val material = Material(name = "Tree", kind = MaterialKind.IMAGE, imageAssetPath = "/tmp/tree.png", imageWidth = 100, imageHeight = 50)
        val aboveA = MaterialPlacement.image(start, material, PagePoint.CENTER, "a").layers
        assertEquals(listOf("a", "Tree", "f", "c", "top"), aboveA.map { if (it.id in setOf("a", "f", "c", "top")) it.id else it.name })
        val inFolder = MaterialPlacement.image(start, material, PagePoint.CENTER, "c").layers.first { it.name == "Tree" }
        assertEquals("f", inFolder.parentId)
        val text = PageElement.Text(id = "t", x = .1f, y = .1f, width = 100f, height = 50f, text = "Hey", layerId = "L")
        val words = Material(name = "Words", kind = MaterialKind.TEXT, elements = listOf(text))
        assertEquals("f", MaterialPlacement.objects(start, words, PagePoint.CENTER, "f").layers.first { it.name == "Words" }.parentId)
    }

    @Test fun dropPointsOutsideThePageAreNotOnIt() {
        assertTrue(PagePoint(.2f, .9f).onPage)
        assertTrue(!PagePoint(-.1f, .5f).onPage)
    }
}
