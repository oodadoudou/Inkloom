package app.inkloom.document

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationLightTableTest {
    private fun layers(table: LightTable, skin: OnionSkin? = null, folderVisible: Boolean = true, extra: List<InkLayer> = emptyList()): List<InkLayer> {
        val folder = InkLayer(id = "f", name = "Walk", role = LayerRole.FOLDER, visible = folderVisible)
        val cels = (0 until 4).map { InkLayer(id = "c$it", name = "Cel $it", parentId = "f", visible = it == 2, opacity = if (it == 0) .5f else 1f) }
        val animation = AnimationFolder(cels = cels.map { AnimationCel(it.id) }, current = "c2", onionSkin = skin, lightTable = table)
        return listOf(folder.copy(animation = animation)) + cels + extra
    }

    @Test fun oldFilesLoadWithAnEmptyLightTableAndTheDefaultOnionColours() {
        val folder = Json.decodeFromString(AnimationFolder.serializer(),
            """{"frameRate":8,"cels":[{"layerId":"a"}],"current":"a","onionSkin":{"before":2,"after":1,"opacity":0.5}}""")
        assertEquals(LightTable(), folder.lightTable)
        assertTrue(folder.lightTable.layerIds.isEmpty())
        assertTrue(folder.lightTable.shown)
        assertEquals(LightTable.DEFAULT_OPACITY, folder.lightTable.opacity, 0f)
        assertEquals(AnimationOnionSkin.PREVIOUS_ARGB, folder.onionSkin!!.previousArgb)
        assertEquals(AnimationOnionSkin.NEXT_ARGB, folder.onionSkin!!.nextArgb)
        // And a saved light table comes back as it was.
        val saved = folder.copy(lightTable = LightTable(listOf("a"), .6f, shown = false))
        assertEquals(saved, Json.decodeFromString(AnimationFolder.serializer(), Json.encodeToString(AnimationFolder.serializer(), saved)))
    }

    @Test fun pinnedCelsShowFaintlyInTheirOwnColoursUnderTheCelBeingDrawn() {
        val shown = AnimationLightTable.cels(layers(LightTable(listOf("c0", "c2", "c3"), opacity = .4f)))
        // The cel being drawn shows normally; a cel's own opacity carries over.
        assertEquals(setOf("c0", "c3"), shown.keys)
        assertEquals(.2f, shown.getValue("c0").opacity, 1e-4f)
        assertEquals(.4f, shown.getValue("c3").opacity, 1e-4f)
        assertNull(shown.getValue("c3").tint)
    }

    @Test fun turnedOffOrInAHiddenFolderNothingShows() {
        assertTrue(AnimationLightTable.cels(layers(LightTable(listOf("c0"), shown = false))).isEmpty())
        assertTrue(AnimationLightTable.cels(layers(LightTable(listOf("c0")), folderVisible = false)).isEmpty())
        assertTrue(AnimationLightTable.cels(layers(LightTable(listOf("gone")))).isEmpty())
    }

    @Test fun onionSkinWinsForANeighbourThatIsAlsoPinned() {
        val all = AnimationOnionSkin.withLightTable(layers(LightTable(listOf("c0", "c3")), skin = OnionSkin(before = 1, after = 1)))
        assertEquals(setOf("c1", "c3", "c0"), all.keys)
        assertEquals(AnimationOnionSkin.NEXT, all.getValue("c3").tint)
        assertNull(all.getValue("c0").tint)
    }

    @Test fun otherLayersShowOnlyWhenHiddenInAShownFolder() {
        val extra = listOf(
            InkLayer(id = "layout", name = "Layout", visible = false),
            InkLayer(id = "shown", name = "Shown"),
            InkLayer(id = "box", name = "Box", role = LayerRole.FOLDER, visible = false),
            InkLayer(id = "boxed", name = "Boxed", parentId = "box", visible = false),
            InkLayer(id = "adjust", name = "Adjust", role = LayerRole.ADJUSTMENT, visible = false),
        )
        val shown = AnimationLightTable.cels(layers(LightTable(listOf("layout", "shown", "boxed", "adjust", "box")), extra = extra))
        assertEquals(setOf("layout"), shown.keys)
    }

    @Test fun pinningTogglesAndPlacingAMaterialKeepsThePins() {
        val page = InkPage(id = "p", title = "P", width = 100f, height = 100f, layers = layers(LightTable()))
        val pinned = AnimationLightTable.toggle(page, "f", "c1")
        assertEquals(listOf("c1"), pinned.layers.first { it.id == "f" }.animation!!.lightTable.layerIds)
        assertTrue(AnimationLightTable.toggle(pinned, "f", "c1").layers.first { it.id == "f" }.animation!!.lightTable.layerIds.isEmpty())

        val placed = AnimationEdits.place(InkPage(id = "q", title = "Q", width = 100f, height = 100f), AnimationEdits.subtree(pinned, "f"))
        val folder = placed.layers.first { it.animation != null }
        val pin = folder.animation!!.lightTable.layerIds.single()
        assertEquals("Cel 1", placed.layers.first { it.id == pin }.name)
    }

    @Test fun onionSkinUsesTheChosenColours() {
        val onion = AnimationOnionSkin.cels(layers(LightTable(), skin = OnionSkin(previousArgb = 0xffcc3344L, nextArgb = 0x00112233L)))
        assertEquals(LayerColorReplacement(0xffcc3344L, 0xffffffffL), onion.getValue("c1").tint)
        // A colour without alpha still tints fully.
        assertEquals(LayerColorReplacement(0xff112233L, 0xffffffffL), onion.getValue("c3").tint)
    }
}
